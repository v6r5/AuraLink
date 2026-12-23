package dev.auralink.zhiyao

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiyaoM1Test {

    @Test
    fun extractsExplicitMemory() {
        val memories = ZhiyaoExtractor.extract("记住我周五要交周报")
        assertEquals(1, memories.size)
        assertEquals("我周五要交周报", memories[0].content)
        assertEquals(ZhiyaoMemoryCategory.FACT, memories[0].category)
        assertTrue(memories[0].confidence >= 0.9)
    }

    @Test
    fun extractsPreferenceAndIdentity() {
        val memories = ZhiyaoExtractor.extract("我喜欢黑咖啡。我叫小林。")
        assertEquals(2, memories.size)
        assertTrue(memories.any { it.category == ZhiyaoMemoryCategory.PREFERENCE && it.content == "黑咖啡" })
        assertTrue(memories.any { it.category == ZhiyaoMemoryCategory.IDENTITY && it.content == "小林" })
    }

    @Test
    fun ignoresSmallTalk() {
        assertTrue(ZhiyaoExtractor.extract("今天天气不错").isEmpty())
        assertTrue(ZhiyaoExtractor.extract("你好").isEmpty())
    }

    @Test
    fun chatCreatesCandidateThenConfirmEditDelete() = runBlocking {
        val repository = ZhiyaoInMemoryRepository()
        val service = ZhiyaoConversationService(repository)

        val first = service.send("记住我不吃香菜")
        assertEquals(2, repository.messages().size)
        assertEquals(1, first.candidates.size)
        assertEquals(ZhiyaoMemoryStatus.CANDIDATE, first.candidates[0].status)
        assertTrue(first.assistantMessage.content.contains("候选"))

        val candidate = first.candidates[0]
        repository.confirmMemory(candidate.id)
        val confirmed = repository.memories().single()
        assertEquals(ZhiyaoMemoryStatus.CONFIRMED, confirmed.status)

        repository.updateMemory(candidate.id, "我不吃香菜和葱")
        assertEquals("我不吃香菜和葱", repository.memories().single().content)

        val second = service.send("你还记得香菜吗")
        assertTrue(second.assistantMessage.content.contains("不吃香菜"))

        repository.deleteMemory(candidate.id)
        assertTrue(repository.memories().isEmpty())
        assertTrue(repository.searchMemories("香菜").isEmpty())
    }

    @Test
    fun rejectsCandidate() = runBlocking {
        val repository = ZhiyaoInMemoryRepository()
        val candidate = repository.addCandidates(
            listOf(ExtractedMemory("我喜欢雨天", ZhiyaoMemoryCategory.PREFERENCE, 0.8)),
            "msg-1"
        ).single()
        repository.rejectMemory(candidate.id)
        assertEquals(ZhiyaoMemoryStatus.REJECTED, repository.memories().single().status)
    }

}
