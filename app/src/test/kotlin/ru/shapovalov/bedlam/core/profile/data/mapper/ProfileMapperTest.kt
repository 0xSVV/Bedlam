package ru.shapovalov.bedlam.core.profile.data.mapper

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.profile.data.local.ProfileEntity
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.ServerCredentials
import ru.shapovalov.hysteria.config.TlsOptions

class ProfileMapperTest {

    private fun entity(name: String) = ProfileEntity(
        id = "p1",
        name = name,
        config = HysteriaConfig(
            server = ServerCredentials("realm://secret@relay.example:443/room", "pw"),
            tls = TlsOptions(),
        ),
        createdAt = 1L,
        updatedAt = 2L,
    )

    @Test
    fun `strips credentials from auto-named Realm profiles`() {
        val domain = entity("realm://secret-token@relay.example:443/private-room?stun=1").toDomain()
        assertEquals("realm://relay.example:443", domain.name)
        assertFalse("secret-token" in domain.name)

        val upper = entity("REALM+HTTP://secret-token@relay.example:8080/room").toDomain()
        assertEquals("REALM+HTTP://relay.example:8080", upper.name)
        assertFalse("secret-token" in upper.name)
    }

    @Test
    fun `legacy names redact embedded URLs and treat a malformed Realm auto-name as one endpoint`() {
        val embedded = entity("Office realm://demo-token@relay.example/room").toDomain()
        assertEquals("Office realm://relay.example", embedded.name)
        assertEquals("realm://secret@relay.example:443/room", embedded.config.server.address)
        assertEquals("[endpoint]", entity("realm://demo-token@relay.example/private room").toDomain().name)
    }

    @Test
    fun `preserves custom profile names untouched`() {
        assertEquals("Home Relay", entity("Home Relay").toDomain().name)
    }
}
