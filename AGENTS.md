# 项目接续入口

先读取 [CURRENT_STATE.md](CURRENT_STATE.md)、[NEXT_STEP.md](NEXT_STEP.md)、[VERIFIED_TECH.md](VERIFIED_TECH.md)、[FAILED_METHODS.md](FAILED_METHODS.md)、[CHANGELOG.md](CHANGELOG.md)、[ARTIFACT_INDEX.md](ARTIFACT_INDEX.md)。原总纲保留：README.md；docs/UX_DESIGN_V1_9_2026-12-24.md；docs/PROGRESS_V1_9_P1_2026-12-24.md。不要把聊天摘要或旧分支当实际源码状态。

## 强制接续规则
1. 新会话先读本目录 CURRENT_STATE、NEXT_STEP、VERIFIED_TECH、FAILED_METHODS、CHANGELOG、ARTIFACT_INDEX，再核对实际分支 HEAD 和原总纲；如不同以新的可核验仓库证据为准。
2. 先恢复实际源码/样本/依赖与历史成果，不凭聊天记忆猜版本，不重复已完成研究。明确区分已提交、已回读、历史报告测试、当前测试、编辑器/实机验收及待办。
3. 每阶段完成前更新六份文件：当前真实工况（提交、产物、验证状态、阻塞、环境）、可执行下一步和验收标准、成功/失败证据、变更历史、所有新增产物路径与 SHA256、存储类别。每个未完成操作记录断点。保留原总纲、历史记录、原件和用户数据。
4. 所有实际成果提交正确研发分支并回读逐文件核验；更新默认分支路由如有变更。未上传或无法回读明确标注；Actions 临时 artifact 不是永久归档，优先正式 Release 或独立 ZIP+SHA256。不得删除历史、覆盖原件、隐瞒失败或虚报成功。
5. 未经本次明确授权不启动付费 Actions 或云构建；文档提交用 [skip ci] 且不改工作流。本机制不是绕过原项目安全门禁的授权。
