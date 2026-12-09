package com.learnassist.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.mapper.HelpEventMapper;
import com.learnassist.model.dto.HelpFeedbackDTO;
import com.learnassist.model.entity.HelpEvent;
import com.learnassist.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 答案反馈。
 *
 * <p>写回 help_event.helpful——这是「用了帮助后是否真的学会了」这条曲线的第一个数据点。
 * 第二个数据点 resolved_independently 由后续复习自测写入。
 */
@Tag(name = "反馈", description = "对 AI 回答的有用性反馈")
@RestController
@RequestMapping("/api/help-events")
@RequiredArgsConstructor
public class HelpEventController {

    private final HelpEventMapper helpEventMapper;
    private final AuthService authService;

    @Operation(summary = "回答是否有用")
    @PostMapping("/feedback")
    public ApiResult<Void> feedback(@Valid @RequestBody HelpFeedbackDTO dto) {
        Long uid = authService.currentUserId();

        HelpEvent event = helpEventMapper.selectOne(Wrappers.<HelpEvent>lambdaQuery()
                .eq(HelpEvent::getMessageId, dto.getMessageId())
                .eq(HelpEvent::getUserId, uid)
                .orderByDesc(HelpEvent::getId)
                .last("limit 1"));

        if (event == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "没有找到这条回答的干预记录");
        }

        HelpEvent patch = new HelpEvent();
        patch.setId(event.getId());
        patch.setHelpful(dto.getHelpful());
        helpEventMapper.updateById(patch);
        return ApiResult.ok();
    }
}
