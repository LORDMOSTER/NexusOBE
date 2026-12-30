package com.nandhatech.nexusobe.service;

import com.nandhatech.nexusobe.model.Faculty;
import com.nandhatech.nexusobe.model.Notification;
import com.nandhatech.nexusobe.repository.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class NotificationService {

    public static class NotificationDto {
        public Long id;
        public String type;
        public String title;
        public String body;
        public String link;
        public boolean read;
        public String readAt;
        public String createdAt;
    }

    public static class NotificationsFeedDto {
        public long unreadCount;
        public List<NotificationDto> items;
    }

    private final NotificationRepository notificationRepository;
    private final CallerIdentityService callerIdentityService;

    public NotificationService(NotificationRepository notificationRepository,
                               CallerIdentityService callerIdentityService) {
        this.notificationRepository = notificationRepository;
        this.callerIdentityService = callerIdentityService;
    }

    @Transactional
    public NotificationDto notify(String recipientUserId, String type, String title, String body, String link) {
        if (recipientUserId == null || recipientUserId.isBlank()) {
            return null;
        }
        Notification n = new Notification();
        n.setUserId(recipientUserId.trim());
        n.setType(type != null ? type.trim() : "INFO");
        n.setTitle(title != null ? title.trim() : "Notification");
        n.setBody(body);
        n.setLink(link);
        n.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return toDto(notificationRepository.save(n));
    }

    @Transactional(readOnly = true)
    public NotificationsFeedDto getNotifications(Long callerUserId,
                                                 String callerFacultyId,
                                                 boolean unreadOnly,
                                                 int limit) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        int boundedLimit = Math.max(1, Math.min(limit, 100));
        PageRequest pageRequest = PageRequest.of(0, boundedLimit);

        List<Notification> rows = unreadOnly
                ? notificationRepository.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(caller.getFacultyId(), pageRequest)
                : notificationRepository.findByUserIdOrderByCreatedAtDesc(caller.getFacultyId(), pageRequest);

        NotificationsFeedDto feed = new NotificationsFeedDto();
        feed.unreadCount = notificationRepository.countByUserIdAndReadAtIsNull(caller.getFacultyId());
        feed.items = rows.stream().map(this::toDto).toList();
        return feed;
    }

    @Transactional
    public Map<String, Object> markRead(Long callerUserId,
                                        String callerFacultyId,
                                        List<Long> ids,
                                        boolean all) {
        Faculty caller = callerIdentityService.resolveRequiredCaller(callerUserId, callerFacultyId);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int updated = 0;
        if (all) {
            updated = notificationRepository.markAllReadByUserId(caller.getFacultyId(), now);
        } else if (ids != null && !ids.isEmpty()) {
            updated = notificationRepository.markIdsReadByUserId(caller.getFacultyId(), ids, now);
        }
        long unreadCount = notificationRepository.countByUserIdAndReadAtIsNull(caller.getFacultyId());
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("updated", updated);
        res.put("unreadCount", unreadCount);
        return res;
    }

    private NotificationDto toDto(Notification n) {
        NotificationDto dto = new NotificationDto();
        dto.id = n.getId();
        dto.type = n.getType();
        dto.title = n.getTitle();
        dto.body = n.getBody();
        dto.link = n.getLink();
        dto.read = n.getReadAt() != null;
        dto.readAt = n.getReadAt() != null ? n.getReadAt().toString() : null;
        dto.createdAt = n.getCreatedAt() != null ? n.getCreatedAt().toString() : null;
        return dto;
    }
}
