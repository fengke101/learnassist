package com.learnassist.service;

import com.learnassist.model.dto.ListModelsDTO;
import com.learnassist.model.dto.LlmConfigSaveDTO;
import com.learnassist.model.dto.TestDraftDTO;
import com.learnassist.model.vo.ConnectionTestVO;
import com.learnassist.model.vo.LlmConfigVO;
import com.learnassist.model.vo.ProviderPresetVO;
import com.learnassist.model.vo.RemoteModelVO;

import java.util.List;

/**
 * 模型配置服务。
 *
 * <p>注意：接口【不】继承 IService，只暴露业务方法。
 * 实现类继承 ServiceImpl 是为了拿批量操作能力，
 * 但 Controller 注入的是本接口，看不见 removeById 这类通用方法——
 * 避免有人绕过校验直接删端点。
 */
public interface LlmConfigService {

    /** 当前用户配置的所有端点 */
    List<LlmConfigVO> list(Long userId);

    /** 厂商预设（从 llm_provider + llm_model 拼出来，不是硬编码） */
    List<ProviderPresetVO> presets();

    /** 新建或更新。id 为空表示新建 */
    LlmConfigVO save(LlmConfigSaveDTO dto, Long id, Long userId);

    void remove(Long id, Long userId);

    /** 编辑回填用：读取当前用户这条链接已保存的明文 API Key（仅本人） */
    String apiKey(Long id, Long userId);

    /** 测试已保存的配置 */
    ConnectionTestVO test(Long id, Long userId);

    /** 拉取模型列表（可传未保存的地址与 Key） */
    List<RemoteModelVO> listModels(ListModelsDTO dto);

    /** 用未保存的表单测试连接 */
    ConnectionTestVO testDraft(TestDraftDTO dto);
}
