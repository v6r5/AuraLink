package dev.auralink.data

/** 能力 key → 中文名；来自契约 capabilities[*].label。未知 key 原样显示。 */
object CapabilityLabels {
    private val labels = mapOf(
        "inbox" to "收件箱",
        "tasks" to "任务列表、详情与动作",
        "dispatch" to "派活",
        "dag" to "DAG 读取、校验与提交",
        "approvals" to "审批队列与决定",
        "models" to "模型目录",
        "model-selection" to "作用域内模型与推理选择",
        "providers" to "API 线路只读投影",
        "memory" to "记忆只读投影",
        "projects" to "项目列表",
        "agents" to "智能体列表",
        "usage" to "用量与免费模型",
        "web-search" to "联网状态",
        "learning" to "自学习提议",
        "writing" to "写作模板与产物",
        "library" to "资料库",
        "files" to "文件查看",
        "maintenance" to "维护与备份",
        "persona" to "人格",
        "emotion" to "情绪",
        "events" to "事件流",
        "vibecoding" to "流程编排（B 路线）",
        "workflow.templates" to "流程模板",
        "workflow.projects" to "流程实例",
        "workflow.dispatch" to "步骤派活与动作",
        "workflow.gates" to "确认门",
        "workflow.artifacts" to "产物引用",
        "workflow.events" to "流程事件",
        "blocks" to "个人功能块（A 路线）"
    )

    fun label(key: String): String = labels[key] ?: key
}
