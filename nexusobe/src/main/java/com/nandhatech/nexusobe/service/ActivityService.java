package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.exception.ForbiddenException;
import com.nandhatech.nexusobe.model.ActivityAction;
import com.nandhatech.nexusobe.model.ActivityEvent;
import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.repository.ActivityEventRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
public class ActivityService {

    public static final int EXPORT_ROW_CAP = 10_000;
    private static final ZoneId APP_ZONE = ZoneId.of("Asia/Kolkata");

    public static class ActivityEventDto {
        public Long id;
        public String occurredAt;
        public String actorId;
        public String actorName;
        public String actorRole;
        public String action;
        public String entityType;
        public String entityId;
        public String courseId;
        public String department;
        public String summary;
        public String details;
        public int count;
    }

    public static class WeeklyBucketDto {
        public String weekLabel;
        public String weekStart;
        public long count;
    }

    public static class ActivityPageDto {
        public List<ActivityEventDto> items;
        public long total;
        public int page;
        public int size;
        public List<WeeklyBucketDto> weeklyActivity;
    }

    private final ActivityEventRepository activityEventRepository;
    private final CallerIdentityService callerIdentityService;

    public ActivityService(ActivityEventRepository activityEventRepository,
                           CallerIdentityService callerIdentityService) {
        this.activityEventRepository = activityEventRepository;
        this.callerIdentityService = callerIdentityService;
    }

    @Transactional(readOnly = true)
    public ActivityPageDto queryActivity(Long callerUserId,
                                         String callerFacultyId,
                                         String actorFilter,
                                         String actionFilter,
                                         String courseFilter,
                                         String fromDateStr,
                                         String toDateStr,
                                         String sortDir,
                                         int page,
                                         int size) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Specification<ActivityEvent> spec = buildScopedSpec(
                caller, actorFilter, actionFilter, courseFilter, fromDateStr, toDateStr);

        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));

        Page<ActivityEvent> pageRes = activityEventRepository.findAll(
                spec, PageRequest.of(safePage, safeSize, Sort.by(direction, "occurredAt", "id")));

        // Build weekly activity series over last 8 weeks within same role scope
        Specification<ActivityEvent> scopeOnlySpec = buildScopedSpec(caller, actorFilter, actionFilter, courseFilter, null, null);
        List<ActivityEvent> chartRows = activityEventRepository.findAll(
                scopeOnlySpec, PageRequest.of(0, 1000, Sort.by(Sort.Direction.DESC, "occurredAt"))).getContent();

        ActivityPageDto out = new ActivityPageDto();
        out.items = pageRes.getContent().stream().map(this::toDto).toList();
        out.total = pageRes.getTotalElements();
        out.page = safePage;
        out.size = safeSize;
        out.weeklyActivity = computeWeeklyBuckets(chartRows);
        return out;
    }

    @Transactional(readOnly = true)
    public String exportCsv(Long callerUserId,
                            String callerFacultyId,
                            String actorFilter,
                            String actionFilter,
                            String courseFilter,
                            String fromDateStr,
                            String toDateStr,
                            String sortDir) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        Specification<ActivityEvent> spec = buildScopedSpec(
                caller, actorFilter, actionFilter, courseFilter, fromDateStr, toDateStr);

        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        List<ActivityEvent> rows = activityEventRepository.findAll(
                spec, PageRequest.of(0, EXPORT_ROW_CAP, Sort.by(direction, "occurredAt", "id"))).getContent();

        StringBuilder sb = new StringBuilder();
        sb.append("Occurred At,Actor ID,Actor Name,Role,Department,Action,Entity Type,Entity ID,Course,Count,Summary\n");
        for (ActivityEvent ev : rows) {
            sb.append(csvCell(ev.getOccurredAt() != null ? ev.getOccurredAt().toString() : "")).append(',')
              .append(csvCell(ev.getActorId())).append(',')
              .append(csvCell(ev.getActorName())).append(',')
              .append(csvCell(ev.getActorRole())).append(',')
              .append(csvCell(ev.getDepartment())).append(',')
              .append(csvCell(ev.getAction() != null ? ev.getAction().name() : "")).append(',')
              .append(csvCell(ev.getEntityType())).append(',')
              .append(csvCell(ev.getEntityId())).append(',')
              .append(csvCell(ev.getCourseId())).append(',')
              .append(csvCell(String.valueOf(ev.getCount()))).append(',')
              .append(csvCell(ev.getSummary()))
              .append('\n');
        }
        return sb.toString();
    }

    private Specification<ActivityEvent> buildScopedSpec(Faculty caller,
                                                         String actorFilter,
                                                         String actionFilter,
                                                         String courseFilter,
                                                         String fromDateStr,
                                                         String toDateStr) {
        boolean isAdmin = callerIdentityService.isAdmin(caller);
        boolean isHod = callerIdentityService.isHod(caller);
        String callerFacId = caller.getFacultyId();
        String callerDept = callerIdentityService.departmentCode(caller);

        OffsetDateTime fromTs = parseFromDate(fromDateStr);
        OffsetDateTime toTs = parseToDate(toDateStr);
        ActivityAction parsedAction = parseAction(actionFilter);

        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Role scoping enforced unconditionally in service layer
            if (isAdmin) {
                // Admin sees institution-wide activity
            } else if (isHod) {
                if (callerDept.isEmpty()) {
                    throw new ForbiddenException("Department scope missing for HOD activity query.");
                }
                predicates.add(cb.or(
                        cb.equal(cb.upper(root.get("department")), callerDept),
                        cb.equal(root.get("actorId"), callerFacId)
                ));
            } else {
                // ROLE_FACULTY -> own events only
                predicates.add(cb.equal(root.get("actorId"), callerFacId));
            }

            if (actorFilter != null && !actorFilter.isBlank() && (isAdmin || isHod)) {
                String pattern = "%" + actorFilter.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("actorId")), pattern),
                        cb.like(cb.lower(root.get("actorName")), pattern)
                ));
            }
            if (parsedAction != null) {
                predicates.add(cb.equal(root.get("action"), parsedAction));
            }
            if (courseFilter != null && !courseFilter.isBlank() && !"ALL".equalsIgnoreCase(courseFilter.trim())) {
                predicates.add(cb.equal(cb.upper(root.get("courseId")), courseFilter.trim().toUpperCase(Locale.ROOT)));
            }
            if (fromTs != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), fromTs));
            }
            if (toTs != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), toTs));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private List<WeeklyBucketDto> computeWeeklyBuckets(List<ActivityEvent> events) {
        LocalDate today = LocalDate.now(APP_ZONE);
        LocalDate currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Map<LocalDate, Long> counts = new LinkedHashMap<>();
        for (int i = 7; i >= 0; i--) {
            counts.put(currentMonday.minusWeeks(i), 0L);
        }
        for (ActivityEvent ev : events) {
            if (ev.getOccurredAt() == null) continue;
            LocalDate day = ev.getOccurredAt().atZoneSameInstant(APP_ZONE).toLocalDate();
            LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if (counts.containsKey(monday)) {
                counts.put(monday, counts.get(monday) + Math.max(1, ev.getCount()));
            }
        }
        List<WeeklyBucketDto> buckets = new ArrayList<>(counts.size());
        for (Map.Entry<LocalDate, Long> e : counts.entrySet()) {
            WeeklyBucketDto b = new WeeklyBucketDto();
            b.weekStart = e.getKey().toString();
            b.weekLabel = e.getKey().getDayOfMonth() + " " + e.getKey().getMonth().name().substring(0, 3);
            b.count = e.getValue();
            buckets.add(b);
        }
        return buckets;
    }

    /**
     * Escapes CSV fields and guards against spreadsheet formula injection by prefixing
     * leading =, +, -, @, tab, or CR characters with a single quote.
     */
    public static String csvCell(String raw) {
        String value = raw != null ? raw : "";
        if (!value.isEmpty()) {
            char first = value.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                value = "'" + value;
            }
        }
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private OffsetDateTime parseFromDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) return null;
        try {
            LocalDate d = LocalDate.parse(dateStr.trim());
            return d.atStartOfDay(APP_ZONE).toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC);
        } catch (Exception ex) {
            return null;
        }
    }

    private OffsetDateTime parseToDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) return null;
        try {
            LocalDate d = LocalDate.parse(dateStr.trim());
            return d.plusDays(1).atStartOfDay(APP_ZONE).minusNanos(1).toOffsetDateTime().withOffsetSameInstant(ZoneOffset.UTC);
        } catch (Exception ex) {
            return null;
        }
    }

    private ActivityAction parseAction(String action) {
        if (action == null || action.isBlank() || "ALL".equalsIgnoreCase(action.trim())) return null;
        try {
            return ActivityAction.valueOf(action.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown activity action filter: " + action);
        }
    }

    private ActivityEventDto toDto(ActivityEvent ev) {
        ActivityEventDto dto = new ActivityEventDto();
        dto.id = ev.getId();
        dto.occurredAt = ev.getOccurredAt() != null ? ev.getOccurredAt().toString() : null;
        dto.actorId = ev.getActorId();
        dto.actorName = ev.getActorName();
        dto.actorRole = ev.getActorRole();
        dto.action = ev.getAction() != null ? ev.getAction().name() : null;
        dto.entityType = ev.getEntityType();
        dto.entityId = ev.getEntityId();
        dto.courseId = ev.getCourseId();
        dto.department = ev.getDepartment();
        dto.summary = ev.getSummary();
        dto.details = ev.getDetails();
        dto.count = ev.getCount();
        return dto;
    }
}
