package com.hrms.backend.service;

import com.hrms.backend.dto.NotificationDto;
import com.hrms.backend.dto.NotificationFeedResponse;
import com.hrms.backend.entity.Notification;
import com.hrms.backend.entity.User;
import com.hrms.backend.exception.ResourceNotFoundException;
import com.hrms.backend.repository.NotificationRepository;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private NotificationService notificationService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(10L);
        user.setEmail("varma@example.com");
    }

    @Test
    void getNotifications_returnsFeedWithUnreadCount() {
        Notification n = new Notification();
        n.setId(1L);
        n.setUserId(10L);
        n.setTitle("Leave Approved");
        n.setMessage("Your leave request was approved.");
        n.setRead(false);
        n.setCreatedAt(Instant.parse("2027-01-01T05:30:00Z"));

        when(userRepository.findByEmailIgnoreCase("varma@example.com")).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(10L, PageRequest.of(0, 20)))
                .thenReturn(List.of(n));
        when(notificationRepository.countByUserIdAndReadFalse(10L)).thenReturn(1L);

        NotificationFeedResponse response = notificationService.getNotifications("varma@example.com", false, 0, 20);

        assertEquals(1L, response.unreadCount());
        assertEquals(1, response.items().size());
        assertEquals("Leave Approved", response.items().get(0).title());
        assertFalse(response.items().get(0).read());
    }

    @Test
    void markAsRead_marksOwnedNotificationAsRead() {
        Notification n = new Notification();
        n.setId(5L);
        n.setUserId(10L);
        n.setTitle("Payslip Available");
        n.setMessage("December payslip is ready.");
        n.setRead(false);

        when(userRepository.findByEmailIgnoreCase("varma@example.com")).thenReturn(Optional.of(user));
        when(notificationRepository.findByIdAndUserId(5L, 10L)).thenReturn(Optional.of(n));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationDto dto = notificationService.markAsRead(5L, "varma@example.com");

        assertTrue(dto.read());
        verify(notificationRepository).save(n);
    }

    @Test
    void markAsRead_throwsWhenNotFoundOrOwnedByAnotherUser() {
        when(userRepository.findByEmailIgnoreCase("varma@example.com")).thenReturn(Optional.of(user));
        when(notificationRepository.findByIdAndUserId(99L, 10L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> notificationService.markAsRead(99L, "varma@example.com"));
    }
}