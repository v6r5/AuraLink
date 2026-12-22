package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 派活目标书的纯逻辑测试（SPEC-v0.12 / AC-1…AC-6）。
 *
 * 只钉可纯函数化的规则：必填、只写非空段、全文上限、标题截断、建议项；
 * UI 渲染与真机交互不在 JVM 断言范围（见 acceptance-v0.12 未验证项）。
 */
class DispatchBriefTest {

    private fun sample(): BriefFields = BriefFields(
        purpose = "把第 3 章拆成 5 个场景卡",
        doneWhen = "5 个场景卡全部落盘且自检通过",
        evidence = "node --test tests/cards.test.mjs\n输出 5 passed",
        antiCheat = "不许跳过测试 / 不许 mock 被测对象",
        boundaries = "只改 docs/cards/，不碰 app/"
    )

    // ---------- 必填 ----------

    @Test
    fun `空目标书直接判空并给出提示`() {
        assertTrue(DispatchBrief.isEmpty(BriefFields()))
        assertEquals(listOf("目标书为空，至少填写「目的」"), DispatchBrief.issues(BriefFields()))
    }

    @Test
    fun `缺完成态与证据时逐条报必填`() {
        val issues = DispatchBrief.issues(BriefFields(purpose = "随便写点"))
        assertTrue(issues.any { it.contains("完成态") })
        assertTrue(issues.any { it.contains("验收证据") })
    }

    @Test
    fun `三项必填齐全时无问题`() {
        assertTrue(DispatchBrief.issues(sample()).isEmpty())
    }

    // ---------- 组合 ----------

    @Test
    fun `只包含非空段落且顺序固定`() {
        val text = DispatchBrief.compose(
            BriefFields(purpose = "P", doneWhen = "D", evidence = "E1\nE2")
        )
        assertEquals("【目标】\nP\n\n【完成态】\nD\n\n【验收证据】\n- E1\n- E2", text)
        assertFalse(text.contains("【反作弊】"))
        assertFalse(text.contains("【地界】"))
    }

    @Test
    fun `证据按行转成列表并去掉项目符号`() {
        val text = DispatchBrief.compose(
            BriefFields(purpose = "P", doneWhen = "D", evidence = "- 跑 A\n* 跑 B\n\n· 跑 C")
        )
        assertTrue(text.contains("- 跑 A"))
        assertTrue(text.contains("- 跑 B"))
        assertTrue(text.contains("- 跑 C"))
        assertFalse(text.contains("- - 跑 A"))
    }

    @Test
    fun `七项齐全时七段都在`() {
        val all = sample().copy(tradeoffs = "算得对 > 做得全 > 做得快", unknowns = "素材来源待定")
        val text = DispatchBrief.compose(all)
        listOf("【目标】", "【完成态】", "【验收证据】", "【反作弊】", "【地界】", "【取舍】", "【待裁决】")
            .forEach { assertTrue("缺少 $it", text.contains(it)) }
    }

    // ---------- 上限 ----------

    @Test
    fun `超过上限时给出超限问题且剩余为负`() {
        // 七项全部填满（300+300+400+300+300+200+300=2100）才真正超过 2000 上限；
        // 只填四项时连同标题与分隔符也才 1300 余字，永远超不了限。
        val big = BriefFields(
            purpose = "P".repeat(300),
            doneWhen = "D".repeat(300),
            evidence = "E".repeat(400),
            antiCheat = "A".repeat(300),
            boundaries = "B".repeat(300),
            tradeoffs = "T".repeat(200),
            unknowns = "U".repeat(300)
        )
        val text = DispatchBrief.compose(big)
        assertTrue(text.length > DispatchBrief.LIMIT)
        assertTrue(DispatchBrief.issues(big).any { it.contains("上限") })
        assertTrue(DispatchBrief.remaining(big) < 0)
    }

    @Test
    fun `字段写入按规格截断`() {
        val fields = DispatchBrief.withField(BriefFields(), "purpose", "字".repeat(999))
        assertEquals(300, fields.purpose.length)
        val unknown = DispatchBrief.withField(BriefFields(), "nope", "保留")
        assertEquals("", unknown.purpose)
    }

    // ---------- 标题 ----------

    @Test
    fun `标题取目的首行并截断`() {
        assertEquals("把第 3 章拆成 5 个场景卡", DispatchBrief.title(sample()))
        val long = BriefFields(purpose = "很长的目的".repeat(30))
        assertEquals(DispatchBrief.TITLE_LIMIT, DispatchBrief.title(long)!!.length)
    }

    @Test
    fun `目的为空时标题退化为完成态否则为 null`() {
        assertEquals("完成态", DispatchBrief.title(BriefFields(doneWhen = "完成态")))
        assertNull(DispatchBrief.title(BriefFields()))
    }

    // ---------- 建议 ----------

    @Test
    fun `缺反作弊与地界时给建议但不阻塞`() {
        val fields = BriefFields(purpose = "P", doneWhen = "D", evidence = "node --test a.test.mjs 输出 3 passed")
        val suggestions = DispatchBrief.suggestions(fields)
        assertTrue(suggestions.any { it.contains("反作弊") })
        assertTrue(suggestions.any { it.contains("地界") })
        assertTrue(DispatchBrief.issues(fields).isEmpty())
    }

    @Test
    fun `证据不像可核对产物时给建议`() {
        val fields = BriefFields(purpose = "P", doneWhen = "D", evidence = "做完了")
        assertTrue(DispatchBrief.suggestions(fields).any { it.contains("可复现命令") })
    }
}
