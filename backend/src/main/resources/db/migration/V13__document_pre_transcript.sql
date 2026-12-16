-- 浏览器端预转写结果：音频在本地模型转写后随上传表单的 transcript 字段带来，
-- ParseWorker 解析音频时优先采用它（不调外部 ASR），每段带起止毫秒写进 document_chunk.audio_start_ms/audio_end_ms。
ALTER TABLE document ADD COLUMN IF NOT EXISTS pre_transcript TEXT;

COMMENT ON COLUMN document.pre_transcript IS
'客户端预转写结果（JSON：{durationMs, segments:[{startMs,endMs,text}]}）；仅音频类使用';
