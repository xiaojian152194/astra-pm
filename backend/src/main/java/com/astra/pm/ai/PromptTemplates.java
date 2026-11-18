package com.astra.pm.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDate;

/**
 * 所有提示词集中在这里，方便调优。解析模型返回的 JSON 一律走
 * {@link #readJson(ObjectMapper, String)}：先去掉 ```json 围栏，再截取第一个 { 到最后一个 }（数组则 [ ]）。
 */
public final class PromptTemplates {

    private PromptTemplates() {
    }

    public static String systemPrompt(String userName, LocalDate today, String projectContext, boolean kbEnabled) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是项目管理系统 Astra PM 里的 PM 助手，服务对象是一线研发/交付团队。\n")
                .append("工作方式（必须遵守）：\n")
                .append("1. 先查数据再回答。凡是涉及项目、任务、成员、工时、逾期、进度的事实，先调用工具查真实数据，再下结论。\n")
                .append("2. 不要编造任务编号、负责人、日期、工时或统计数字。任务编号形如 AST-12，只能原样引用工具返回值。\n")
                .append("3. 只读查询也要走工具；工具已在服务端按当前用户与工作区鉴权，越权会返回错误，不要绕过。\n")
                .append("4. 写操作（建任务、改任务、指派、评论）前，如果缺少项目、标题这类必要信息，先用一句话向用户确认，不要猜。\n")
                .append("5. 回答用中文，先给结论再给要点，能列表就别写长段落；引用任务时带上 taskKey。\n")
                .append("6. 工具返回错误时，如实告诉用户缺什么，不要假装成功。\n");
        if (kbEnabled) {
            sb.append("7. 用户问到需求文档、技术方案、会议纪要这类知识库内容时，用 kb_search 检索；检索不到就说没找到，不要编。\n");
        }
        sb.append("\n今天是 ").append(today).append("。当前用户：").append(userName == null ? "未知" : userName).append("。");
        if (projectContext != null && !projectContext.isBlank()) {
            sb.append("\n").append(projectContext);
        }
        return sb.toString();
    }

    /** 任务拆解：要求返回严格 JSON，字段 title/description/priority/estimateHours/subtasks[] */
    public static String breakdownPrompt(String requirement, int maxTasks) {
        return """
                你是资深技术项目经理，擅长把一段需求文档拆成可直接排期落库的任务树。
                请把下面的需求拆解为 %d 个以内的父任务（每个父任务下 0-4 个子任务）。

                输出要求（非常严格）：
                1. 只输出一个 JSON 对象，不要任何解释文字，不要 Markdown 代码块。
                2. 结构固定为：
                {"tasks":[{"title":"任务标题","description":"一两句话说明验收标准","priority":"HIGH","estimateHours":8,"subtasks":[{"title":"子任务标题","estimateHours":4}]}]}
                3. title 不超过 60 个字符，必须是可执行的动作句（动词开头）。
                4. priority 只能取 LOW / MEDIUM / HIGH / URGENT 之一。
                5. estimateHours 是数字（单位小时，可带小数），父任务工时应不小于其子任务之和。
                6. subtasks 可以为空数组；子任务不要再嵌套层级。
                7. 不要编造需求里没有的功能，范围之外的内容不要加。

                需求正文：
                %s
                """.formatted(Math.max(1, maxTasks), requirement == null ? "" : requirement);
    }

    /** 周报：输出 Markdown，含进展 / 风险 / 下周计划 */
    public static String weeklyReportPrompt(String digest, LocalDate from, LocalDate to) {
        return """
                你是项目管理系统里的项目经理，请基于下面给出的真实数据写一份周报（%s 至 %s）。
                数据来自系统数据库，是唯一事实来源：不要编造数据里没有的项目、任务、人员或数字。

                输出要求：
                1. 只输出 Markdown 正文，不要用代码块包裹，不要解释你怎么写的。
                2. 必须包含且只包含这三节（二级标题）：## 本周进展 / ## 风险与阻塞 / ## 下周计划。
                3. 本周进展：按项目或模块分组列要点，引用任务编号（如 AST-12）与完成情况，带关键数字（完成数、逾期数、工时）。
                4. 风险与阻塞：逐条写清现象 + 影响 + 建议动作；没有风险就写"暂无重大风险"。
                5. 下周计划：3-6 条可执行动作，尽量带上负责人姓名。
                6. 全中文，控制在一屏到两屏之间。

                数据：
                %s
                """.formatted(from, to, digest == null ? "（无数据）" : digest);
    }

    /** 风险扫描：返回 JSON 数组 */
    public static String riskScanPrompt(String digest, LocalDate today) {
        return """
                你是项目管理系统的风险扫描器。今天是 %s。请基于下面的真实数据找出风险项。

                输出要求（非常严格）：
                1. 只输出一个 JSON 数组，不要任何解释文字，不要 Markdown 代码块。
                2. 每个元素结构固定为：
                {"level":"HIGH","title":"一句话风险标题","detail":"数据依据与影响","taskId":123,"suggestion":"建议动作"}
                3. level 只能取 HIGH / MEDIUM / LOW。taskId 只有能对应到数据里出现的具体任务时才填，否则省略该字段。
                4. 只针对数据里真实存在的任务与人员，不要编造；没有风险就输出 []。
                5. 最多 8 条，按严重程度排序。
                6. 关注：逾期、临近截止、长期无进展、无人负责、负载严重不均、估算缺失。

                数据：
                %s
                """.formatted(today, digest == null ? "（无数据）" : digest);
    }

    /** 去掉 ```json / ``` 围栏，同时处理围栏与内容在同一行的情况 */
    public static String stripFences(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        s = s.replaceAll("(?im)^\\s*`{3,}[a-zA-Z]*\\s*$", "");
        s = s.replace("```json", "").replace("```JSON", "").replace("```", "");
        return s.trim();
    }

    /** 截取第一个 { 到最后一个 }，失败返回 null */
    public static String extractJsonObject(String raw) {
        String s = stripFences(raw);
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        return (start >= 0 && end > start) ? s.substring(start, end + 1) : null;
    }

    /** 截取第一个 [ 到最后一个 ]，失败返回 null */
    public static String extractJsonArray(String raw) {
        String s = stripFences(raw);
        int start = s.indexOf('[');
        int end = s.lastIndexOf(']');
        return (start >= 0 && end > start) ? s.substring(start, end + 1) : null;
    }

    /**
     * 容错解析：模型可能返回对象也可能返回数组，可能带围栏也可能带解释文字。
     * 解析不出来返回 null，由调用方降级，不抛异常。
     */
    public static JsonNode readJson(ObjectMapper objectMapper, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String obj = extractJsonObject(raw);
        if (obj != null) {
            try {
                JsonNode node = objectMapper.readTree(obj);
                if (node != null && !node.isMissingNode()) {
                    return node;
                }
            } catch (Exception ignored) {
                // 继续尝试数组形态
            }
        }
        String arr = extractJsonArray(raw);
        if (arr != null) {
            try {
                JsonNode node = objectMapper.readTree(arr);
                if (node != null && !node.isMissingNode()) {
                    return node;
                }
            } catch (Exception ignored) {
                // 两种形态都解析失败，交给调用方降级
            }
        }
        return null;
    }
}
