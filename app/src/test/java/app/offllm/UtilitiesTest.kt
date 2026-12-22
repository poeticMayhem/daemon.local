package app.offllm
import org.junit.Assert.*
import org.junit.Test
class UtilitiesTest {
 @Test fun arithmetic(){assertEquals("10",OfflineUtilities.calculate("(42+8)/5"));assertEquals("1",OfflineUtilities.calculate("-3*2+7"));assertTrue(runCatching{OfflineUtilities.calculate("1/0")}.isFailure);assertTrue(runCatching{OfflineUtilities.calculate("alert(1)")}.isFailure)}
 @Test fun stats(){assertTrue(OfflineUtilities.stats("hello world").contains("Words: 2"))}
}
