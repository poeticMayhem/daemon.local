package app.offllm

import org.junit.Assert.*
import org.junit.Test

class PersonaTest {
    @Test fun personasHaveUniqueIdsAndSafeTemperatures() {
        assertEquals(Personas.all.size, Personas.all.map { it.id }.toSet().size)
        assertTrue(Personas.all.all { it.name.isNotBlank() && it.tagline.isNotBlank() && it.systemPrompt.isNotBlank() })
        assertTrue(Personas.all.all { it.temperature in 0f..1.5f })
    }
    @Test fun unknownPersonaFallsBackToDaemon() {
        assertEquals("daemon", Personas.byId("missing").id)
        assertEquals("forge", Personas.byId("forge").id)
        assertEquals("daemon", Personas.byId(null).id)
    }
    @Test fun starterModelsPointAtHttpsPages() {
        assertTrue(Starters.all.isNotEmpty())
        assertTrue(Starters.all.all { it.url.startsWith("https://") && it.name.isNotBlank() && it.detail.isNotBlank() && it.note.isNotBlank() })
    }
}
