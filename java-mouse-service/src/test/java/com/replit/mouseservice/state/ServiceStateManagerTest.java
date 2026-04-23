package com.replit.mouseservice.state;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceStateManagerTest {

    @Test
    void notifiesListenersOnTransition() {
        ServiceStateManager manager = new ServiceStateManager(ServiceState.PAUSED);
        List<ServiceState[]> events = new ArrayList<>();
        manager.addListener((prev, next) -> events.add(new ServiceState[]{prev, next}));

        manager.transitionTo(ServiceState.ACTIVE);
        manager.transitionTo(ServiceState.PAUSED);
        manager.transitionTo(ServiceState.PAUSED); // no-op, no event

        assertEquals(2, events.size());
        assertEquals(ServiceState.PAUSED, events.get(0)[0]);
        assertEquals(ServiceState.ACTIVE, events.get(0)[1]);
        assertEquals(ServiceState.ACTIVE, events.get(1)[0]);
        assertEquals(ServiceState.PAUSED, events.get(1)[1]);
    }

    @Test
    void terminalStopBlocksFurtherTransitionsAndEvents() {
        ServiceStateManager manager = new ServiceStateManager(ServiceState.ACTIVE);
        List<ServiceState> targets = new ArrayList<>();
        manager.addListener((prev, next) -> targets.add(next));

        assertTrue(manager.transitionTo(ServiceState.STOPPED));
        // STOPPED is terminal — no listener call should happen.
        manager.transitionTo(ServiceState.ACTIVE);

        assertEquals(List.of(ServiceState.STOPPED), targets);
    }

    @Test
    void misbehavingListenerDoesNotBlockOthers() {
        ServiceStateManager manager = new ServiceStateManager(ServiceState.PAUSED);
        List<ServiceState> seen = new ArrayList<>();
        manager.addListener((prev, next) -> { throw new RuntimeException("boom"); });
        manager.addListener((prev, next) -> seen.add(next));

        manager.transitionTo(ServiceState.ACTIVE);

        assertEquals(List.of(ServiceState.ACTIVE), seen);
    }

    @Test
    void removedListenerStopsReceivingEvents() {
        ServiceStateManager manager = new ServiceStateManager(ServiceState.PAUSED);
        List<ServiceState> seen = new ArrayList<>();
        ServiceStateManager.StateChangeListener listener = (prev, next) -> seen.add(next);
        manager.addListener(listener);

        manager.transitionTo(ServiceState.ACTIVE);
        manager.removeListener(listener);
        manager.transitionTo(ServiceState.PAUSED);

        assertEquals(List.of(ServiceState.ACTIVE), seen);
    }
}
