package lk.argus.api.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.graph.RingService.Ring;
import lk.argus.api.persistence.GraphRepository.DeviceLink;
import lk.argus.api.persistence.GraphRepository.TransferCycle;
import org.junit.jupiter.api.Test;

class RingServiceTest {

    @Test
    void groupsAccountsConnectedThroughSharedDevices() {
        var links = List.of(
                new DeviceLink("A1", "A2", "D1"), new DeviceLink("A1", "A3", "D1"), new DeviceLink("A2", "A3", "D1"),
                new DeviceLink("B1", "B2", "D2"));
        List<Ring> rings = RingService.build(links, List.of(), Map.of("A2", new int[] {4, 90}), Map.of(), 3);

        assertEquals(1, rings.size());
        Ring ring = rings.get(0);
        assertEquals(List.of("A1", "A2", "A3"), ring.accounts());
        assertEquals(List.of("D1"), ring.sharedDevices());
        assertEquals(4, ring.alertCount());
        assertEquals(90, ring.maxScore());
    }

    @Test
    void transferLoopMergesWithDeviceHubGroup() {
        var links = List.of(new DeviceLink("A1", "A2", "D1"), new DeviceLink("A1", "A3", "D1"), new DeviceLink("A2", "A3", "D1"));
        var cycles = List.of(new TransferCycle(List.of("A3", "A4", "A5")));
        UUID caseId = UUID.randomUUID();
        List<Ring> rings = RingService.build(links, cycles, Map.of(), Map.of("A4", caseId), 3);

        assertEquals(1, rings.size());
        assertEquals(List.of("A1", "A2", "A3", "A4", "A5"), rings.get(0).accounts());
        assertEquals(1, rings.get(0).transferCycles().size());
        assertEquals(List.of(caseId), rings.get(0).activeCaseIds());
    }

    @Test
    void deviceSharedByOnlyTwoAccountsIsNotARingHub() {
        // chain of pair-wise sharing: A1-A2 on D1, A2-A3 on D2, A3-A4 on D3 must not become one big ring
        var links = List.of(new DeviceLink("A1", "A2", "D1"), new DeviceLink("A2", "A3", "D2"), new DeviceLink("A3", "A4", "D3"));
        assertTrue(RingService.build(links, List.of(), Map.of(), Map.of(), 3).isEmpty());
    }

    @Test
    void smallGroupsBelowMinimumSizeAreIgnored() {
        var rings = RingService.build(List.of(new DeviceLink("X1", "X2", "D9")), List.of(), Map.of(), Map.of(), 3);
        assertTrue(rings.isEmpty());
    }
}
