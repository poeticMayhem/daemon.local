package app.offllm
import org.junit.Assert.*
import org.junit.Test
class VaultIndexTest {
    @Test fun scopedSearch() {
        val a=VaultChunk("a","Manual","manual.pdf",0,"Page 7","Project Hermes uses port 4173","Work")
        val b=VaultChunk("b","Notes","notes.txt",0,null,"Project Hermes uses port 1234","Personal")
        val index=VaultRetrieval.index(listOf(a,b))
        assertEquals("a",index.rank("Hermes port","Work").first().chunk.documentId)
        assertEquals("b",index.rank("Hermes port","Personal").first().chunk.documentId)
        assertTrue(index.rank("missing","Work").isEmpty())
        assertEquals(2,index.rank("Hermes port").size)
    }
}
