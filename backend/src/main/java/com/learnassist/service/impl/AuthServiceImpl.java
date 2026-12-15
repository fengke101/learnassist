package com.learnassist.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.AppUserMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.dto.ChangePasswordDTO;
import com.learnassist.model.dto.LoginDTO;
import com.learnassist.model.dto.RegisterDTO;
import com.learnassist.model.dto.ResetPasswordDTO;
import com.learnassist.model.dto.UpdateProfileDTO;
import com.learnassist.model.entity.AppUser;
import com.learnassist.model.vo.AuthResultVO;
import com.learnassist.model.vo.AuthUserVO;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.learnassist.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl extends ServiceImpl<AppUserMapper, AppUser> implements AuthService {

    /** 验证码有效期 */
    private static final Duration CODE_TTL = Duration.ofMinutes(5);

    private static final String CODE_KEY = "auth:reset:%s";

    /** 登录失败计数，用于简单限流 */
    private static final String FAIL_KEY = "auth:fail:%s";
    private static final int MAX_FAIL = 5;
    private static final Duration FAIL_TTL = Duration.ofMinutes(10);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final DocumentMapper documentMapper;

    /** 找回密码验证码（5 分钟过期）；单机版走进程内缓存，不依赖 Redis */
    private final Cache<String, String> resetCodes = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(CODE_TTL)
            .build();

    /** 登录失败计数（10 分钟过期），防暴力破解 */
    private final Cache<String, Integer> loginFails = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(FAIL_TTL)
            .build();

    /** 本地免登录（单机版默认开启）：首次调用自动建一个本地用户 */
    @Value("${learnassist.local-user.enabled:true}")
    private boolean localUserEnabled;

    @Value("${learnassist.local-user.username:local}")
    private String localUsername;

    @Value("${learnassist.local-user.password:local}")
    private String localPassword;

    /* ==================== 登录注册 ==================== */

    @Override
    public AuthResultVO login(LoginDTO dto) {
        String username = dto.getUsername().trim();

        // 简单的失败次数限制，防暴力破解
        String failKey = FAIL_KEY.formatted(username);
        Integer fails = loginFails.getIfPresent(failKey);
        if (fails != null && fails >= MAX_FAIL) {
            throw new BizException(ErrorCode.FORBIDDEN, "尝试次数过多，请 10 分钟后再试");
        }

        AppUser user = findByAccount(username);
        if (user == null || !BCrypt.checkpw(dto.getPassword(), user.getPasswordHash())) {
            recordFail(failKey, fails);
            // 不区分"用户不存在"和"密码错误"，避免账号枚举
            throw new BizException(ErrorCode.UNAUTHORIZED, "用户名或密码不正确");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已停用");
        }

        loginFails.invalidate(failKey);
        StpUtil.login(user.getId());
        log.info("用户登录成功 id={} username={}", user.getId(), user.getUsername());
        return buildResult(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuthResultVO localLogin() {
        if (!localUserEnabled) {
            throw new BizException(ErrorCode.NOT_FOUND, "当前部署未启用本地免登录");
        }
        String username = localUsername == null || localUsername.isBlank()
                ? "local" : localUsername.trim();
        AppUser user = findByUsername(username);
        if (user == null) {
            // 单机接管：上一版（多用户）已经在库里建过账号时，优先接管资料最多的那位，
            // 不新建空账号把旧资料隔离到看不见
            Long topOwner = documentMapper.findTopDocumentOwner();
            if (topOwner != null) {
                user = getById(topOwner);
            }
        }
        if (user == null) {
            user = getOne(Wrappers.<AppUser>lambdaQuery()
                    .orderByAsc(AppUser::getId)
                    .last("limit 1"));
        }
        if (user == null) {
            user = new AppUser();
            user.setUsername(username);
            user.setPasswordHash(BCrypt.hashpw(
                    localPassword == null || localPassword.isBlank() ? "local" : localPassword));
            user.setInitials(initialOf(username));
            user.setStatus("ACTIVE");
            user.setCreatedAt(OffsetDateTime.now());
            user.setUpdatedAt(OffsetDateTime.now());
            save(user);
            log.info("已创建本地默认用户 {}（单机免登录）", username);
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "本地账号已停用");
        }
        StpUtil.login(user.getId());
        log.info("本地免登录 id={} username={}", user.getId(), user.getUsername());
        return buildResult(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuthResultVO register(RegisterDTO dto) {
        String username = dto.getUsername().trim();
        if (findByUsername(username) != null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "用户名已被占用");
        }
        if (dto.getEmail() != null && !dto.getEmail().isBlank()
                && findByEmail(dto.getEmail().trim()) != null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "邮箱已被注册");
        }

        AppUser user = new AppUser();
        user.setUsername(username);
        user.setEmail(blankToNull(dto.getEmail()));
        user.setPasswordHash(BCrypt.hashpw(dto.getPassword()));
        user.setInitials(initialOf(username));
        user.setStatus("ACTIVE");
        user.setCreatedAt(OffsetDateTime.now());
        user.setUpdatedAt(OffsetDateTime.now());
        save(user);

        StpUtil.login(user.getId());
        log.info("用户注册成功 id={} username={}", user.getId(), username);
        return buildResult(user);
    }

    /* ==================== 当前用户 ==================== */

    @Override
    public AuthUserVO me() {
        return toVO(getById(currentUserId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuthUserVO updateProfile(UpdateProfileDTO dto) {
        Long uid = currentUserId();
        AppUser user = getById(uid);

        if (dto.getUsername() != null && !dto.getUsername().isBlank()) {
            String name = dto.getUsername().trim();
            AppUser exist = findByUsername(name);
            if (exist != null && !exist.getId().equals(uid)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "用户名已被占用");
            }
            user.setUsername(name);
            user.setInitials(initialOf(name));
        }
        if (dto.getEmail() != null) {
            user.setEmail(blankToNull(dto.getEmail()));
        }
        user.setUpdatedAt(OffsetDateTime.now());
        updateById(user);
        return toVO(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(ChangePasswordDTO dto) {
        Long uid = currentUserId();
        AppUser user = getById(uid);
        if (!BCrypt.checkpw(dto.getOldPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "当前密码不正确");
        }
        user.setPasswordHash(BCrypt.hashpw(dto.getNewPassword()));
        user.setUpdatedAt(OffsetDateTime.now());
        updateById(user);
        // 改密后强制下线，要求用新密码重新登录
        StpUtil.logout(uid);
        log.info("用户 {} 修改了密码，已强制下线", uid);
    }

    /* ==================== 找回密码 ==================== */

    @Override
    public void sendResetCode(String target) {
        AppUser user = findByAccount(target.trim());
        if (user == null) {
            // 不暴露账号是否存在，静默返回
            log.info("找回密码请求的目标不存在，已静默忽略");
            return;
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        resetCodes.put(CODE_KEY.formatted(target.trim()), code);

        // 真实环境应发短信/邮件，开发环境打到日志里
        log.warn("[开发环境] 找回密码验证码 target={} code={}（5 分钟内有效）", target, code);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(ResetPasswordDTO dto) {
        String key = CODE_KEY.formatted(dto.getTarget().trim());
        String cached = resetCodes.getIfPresent(key);
        if (cached == null || !cached.equals(dto.getCode())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "验证码错误或已过期");
        }
        AppUser user = findByAccount(dto.getTarget().trim());
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        user.setPasswordHash(BCrypt.hashpw(dto.getPassword()));
        user.setUpdatedAt(OffsetDateTime.now());
        updateById(user);
        resetCodes.invalidate(key);
        StpUtil.logout(user.getId());
        log.info("用户 {} 重置了密码", user.getId());
    }

    @Override
    public void logout() {
        StpUtil.logout();
    }

    @Override
    public Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
    }

    /* ==================== 内部 ==================== */

    private void recordFail(String failKey, Integer current) {
        loginFails.put(failKey, current == null ? 1 : current + 1);
    }

    private AuthResultVO buildResult(AppUser user) {
        AuthResultVO vo = new AuthResultVO();
        String token = StpUtil.getTokenValue();
        vo.setAccessToken(token);
        vo.setRefreshToken(token);
        // 与 application-dev.yml 里的 sa-token.timeout 保持一致
        vo.setExpiresIn(7200);
        vo.setUser(toVO(user));
        return vo;
    }

    private AuthUserVO toVO(AppUser u) {
        AuthUserVO vo = new AuthUserVO();
        vo.setId(u.getId());
        vo.setUsername(u.getUsername());
        vo.setEmail(u.getEmail());
        vo.setInitials(u.getInitials());
        vo.setCreatedAt(u.getCreatedAt());
        return vo;
    }

    /** 按用户名或邮箱找账号 */
    private AppUser findByAccount(String account) {
        if (account == null || account.isBlank()) {
            return null;
        }
        AppUser byName = findByUsername(account);
        return byName != null ? byName : findByEmail(account);
    }

    private AppUser findByUsername(String username) {
        return getOne(Wrappers.<AppUser>lambdaQuery()
                .eq(AppUser::getUsername, username).last("limit 1"));
    }

    private AppUser findByEmail(String email) {
        return getOne(Wrappers.<AppUser>lambdaQuery()
                .eq(AppUser::getEmail, email).last("limit 1"));
    }

    private String initialOf(String name) {
        return name == null || name.isEmpty()
                ? "?" : name.substring(0, 1).toUpperCase();
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
