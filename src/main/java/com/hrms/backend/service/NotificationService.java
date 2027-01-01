package com.hrms.backend.service;

import com.hrms.backend.dto.NotificationDto;
import com.hrms.backend.dto.NotificationFeedResponse;
import com.hrms.backend.entity.Notification;
import com.hrms.backend.entity.User;
import com.hrms.backend.exception.ResourceNotFoundException;
import com.hrms.backend.repository.NotificationRepository;
import com.hrms.backend.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public NotificationService(NotificationRepository notificationRepository,
                               UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public NotificationFeedResponse getNotifications(String userEmail, boolean unreadOnly, int page, int size) {
        Long userId = resolveUserId(userEmail);
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), safeSize);

        List<Notification> rows = unreadOnly
                ? notificationRepository.findByUserIdAndReadFalseOrderByCreatedAtDesc(userId, pageable)
                : notificationRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable);

        long unreadCount = notificationRepository.countByUserIdAndReadFalse(userId);
        List<NotificationDto> items = rows.stream().map(NotificationDto::from).toList();
        return new NotificationFeedResponse(unreadCount, items);
    }

    @Transactional
    public NotificationDto markAsRead(Long notificationId, String userEmail) {
        Long userId = resolveUserId(userEmail);
        Notification notification = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found: " + notificationId));

        if (!notification.isRead()) {
            notification.setRead(true);
            notification = notificationRepository.save(notification);
        }
        return NotificationDto.from(notification);
    }

    @Transactional
    public int markAllAsRead(String userEmail) {
        Long userId = resolveUserId(userEmail);
        return notificationRepository.markAllAsReadByUserId(userId);
    }

    @Transactional
    public NotificationDto createNotification(Long userId, String title, String message, String type, String referenceId) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setType(type);
        notification.setReferenceId(referenceId);
        notification.setRead(false);
        return NotificationDto.from(notificationRepository.save(notification));
    }

    private Long resolveUserId(String userEmail) {
        User user = userRepository.findByEmailIgnoreCase(userEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userEmail));
        return user.getId();
    }
}