package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.api.AlmanacApi;
import dev.sirbepy.mc.almanac.api.ServiceAlmanacApi;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTest extends AlmanacTestBase {

    @Test
    void otherPluginsFindTheApiInTheServicesManager() {
        ServiceAlmanacApi.register(server.getServicesManager(), MockBukkit.createMockPlugin(), service);
        AlmanacApi api = server.getServicesManager().load(AlmanacApi.class);
        assertNotNull(api);

        assertFalse(api.hasSet(alice.getUniqueId(), "merchants_eye"));
        assertEquals(0.0, api.merchantBonus(alice.getUniqueId()));

        giveSet(alice, "merchants_eye");
        assertTrue(api.hasSet(alice.getUniqueId(), "merchants_eye"));
        assertEquals(0.10, api.merchantBonus(alice.getUniqueId()), 1e-9);
    }
}
