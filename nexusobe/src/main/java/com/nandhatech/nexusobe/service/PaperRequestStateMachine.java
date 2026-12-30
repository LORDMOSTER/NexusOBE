package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.exception.ConflictException;
import com.nandhatech.nexusobe.model.PaperRequestStatus;

import java.util.*;

/**
 * Explicit transition table for the PaperRequest lifecycle.
 */
public final class PaperRequestStateMachine {

    private static final EnumSet<PaperRequestStatus> OPEN_STATUSES = EnumSet.of(
            PaperRequestStatus.REQUESTED,
            PaperRequestStatus.IN_PROGRESS,
            PaperRequestStatus.SUBMITTED,
            PaperRequestStatus.CHANGES_REQUESTED
    );

    private static final Map<PaperRequestStatus, Set<PaperRequestStatus>> TRANSITIONS;

    static {
        EnumMap<PaperRequestStatus, Set<PaperRequestStatus>> map = new EnumMap<>(PaperRequestStatus.class);
        map.put(PaperRequestStatus.REQUESTED, EnumSet.of(
                PaperRequestStatus.IN_PROGRESS,
                PaperRequestStatus.DECLINED,
                PaperRequestStatus.CANCELLED
        ));
        map.put(PaperRequestStatus.IN_PROGRESS, EnumSet.of(
                PaperRequestStatus.SUBMITTED,
                PaperRequestStatus.CANCELLED
        ));
        map.put(PaperRequestStatus.SUBMITTED, EnumSet.of(
                PaperRequestStatus.APPROVED,
                PaperRequestStatus.CHANGES_REQUESTED,
                PaperRequestStatus.CANCELLED
        ));
        map.put(PaperRequestStatus.CHANGES_REQUESTED, EnumSet.of(
                PaperRequestStatus.IN_PROGRESS,
                PaperRequestStatus.CANCELLED
        ));
        map.put(PaperRequestStatus.DECLINED, EnumSet.noneOf(PaperRequestStatus.class));
        map.put(PaperRequestStatus.APPROVED, EnumSet.noneOf(PaperRequestStatus.class));
        map.put(PaperRequestStatus.CANCELLED, EnumSet.noneOf(PaperRequestStatus.class));
        TRANSITIONS = Collections.unmodifiableMap(map);
    }

    private PaperRequestStateMachine() {}

    public static Set<PaperRequestStatus> openStatuses() {
        return Collections.unmodifiableSet(OPEN_STATUSES);
    }

    public static boolean isOpen(PaperRequestStatus status) {
        return status != null && OPEN_STATUSES.contains(status);
    }

    public static boolean isAllowed(PaperRequestStatus from, PaperRequestStatus to) {
        if (from == null || to == null) return false;
        Set<PaperRequestStatus> allowed = TRANSITIONS.get(from);
        return allowed != null && allowed.contains(to);
    }

    public static void assertTransitionAllowed(PaperRequestStatus from, PaperRequestStatus to) {
        if (!isAllowed(from, to)) {
            throw new ConflictException("Illegal paper request transition from " + from + " to " + to + ".");
        }
    }
}
