package lk.argus.api.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lk.argus.api.graph.RingService.Ring;
import lk.argus.api.persistence.GraphRepository.DeviceLink;
import lk.argus.api.persistence.GraphRepository.TransferCycle;
import lk.argus.api.persistence.GraphRepository;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @Test
    void graphViewHasMemberAccountsHubDevicesAndRingTransfersOnly() {
        GraphRepository repo = mock(GraphRepository.class);
        UUID caseId = UUID.randomUUID();
        when(repo.deviceLinks()).thenReturn(List.of(new DeviceLink("A1", "A2", "D1"), new DeviceLink("A1", "A3", "D1"), new DeviceLink("A2", "A3", "D1")));
        when(repo.transferCycles()).thenReturn(List.of());
        when(repo.alertStats()).thenReturn(Map.of("A1", new int[] {3, 90}));
        when(repo.activeCases()).thenReturn(Map.of("A1", caseId));
        when(repo.countries(List.of("A1", "A2", "A3"))).thenReturn(Map.of("A1", "LK"));
        when(repo.deviceEdges(List.of("A1", "A2", "A3"))).thenReturn(List.of(
                new GraphRepository.DeviceEdge("A1", "D1", 4), new GraphRepository.DeviceEdge("A1", "OTHER", 1)));
        when(repo.transferEdgesAmong(List.of("A1", "A2", "A3"))).thenReturn(List.of(
                new GraphRepository.TransferEdge("A1", "A2", 2, new BigDecimal("500"))));

        var view = new RingService(repo).graphOf("A2").orElseThrow();

        assertEquals("ring-A1", view.ringId());
        assertEquals(4, view.nodes().size()); // 3 accounts + hub device D1
        var a1 = view.nodes().stream().filter(n -> n.id().equals("A1")).findFirst().orElseThrow();
        assertEquals(caseId, a1.caseId());
        assertEquals(90, a1.maxScore());
        assertEquals("LK", a1.country());
        // the one-off device OTHER is not drawn; only the hub device edge and the ring transfer are
        assertEquals(2, view.edges().size());
        assertTrue(view.edges().stream().noneMatch(e -> e.target().equals("OTHER")));
    }

    @Test
    void graphViewIsEmptyForAccountsOutsideAnyRing() {
        GraphRepository repo = mock(GraphRepository.class);
        when(repo.deviceLinks()).thenReturn(List.of());
        when(repo.transferCycles()).thenReturn(List.of());
        when(repo.alertStats()).thenReturn(Map.of());
        when(repo.activeCases()).thenReturn(Map.of());
        assertTrue(new RingService(repo).graphOf("LONER").isEmpty());
    }
}
