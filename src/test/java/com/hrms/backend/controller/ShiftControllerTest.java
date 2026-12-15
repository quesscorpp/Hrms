package com.hrms.backend.controller;

import com.hrms.backend.entity.Role;
import com.hrms.backend.entity.Shift;
import com.hrms.backend.entity.User;
import com.hrms.backend.repository.ShiftRepository;
import com.hrms.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShiftControllerTest {

    @Mock private ShiftRepository shiftRepository;
    @Mock private UserRepository userRepository;

    private ShiftController controller;
    private Authentication hrAuth;
    private Authentication empAuth;

    @BeforeEach
    void setUp() {
        controller = new ShiftController(shiftRepository, userRepository);
        hrAuth = new UsernamePasswordAuthenticationToken("hr@hrms.test", "pw", List.of());
        empAuth = new UsernamePasswordAuthenticationToken("emp@hrms.test", "pw", List.of());

        Role hrRole = new Role();
        hrRole.setName("HR_ADMIN");
        User hrUser = new User();
        hrUser.setEmail("hr@hrms.test");
        hrUser.setRole(hrRole);
        when(userRepository.findByEmail("hr@hrms.test")).thenReturn(Optional.of(hrUser));

        Role empRole = new Role();
        empRole.setName("EMPLOYEE");
        User empUser = new User();
        empUser.setEmail("emp@hrms.test");
        empUser.setRole(empRole);
        when(userRepository.findByEmail("emp@hrms.test")).thenReturn(Optional.of(empUser));
    }

    private Shift validShift(String name) {
        Shift s = new Shift();
        s.setName(name);
        s.setStartTime(LocalTime.of(9, 0));
        s.setEndTime(LocalTime.of(18, 0));
        s.setBreakDurationMinutes(60);
        return s;
    }

    @Test
    void crudValidationAndConflictFlows() {
        when(shiftRepository.findAll()).thenReturn(List.of(new Shift()));
        assertEquals(1, controller.list().size());

        Shift s = validShift("General");
        assertEquals(HttpStatus.FORBIDDEN, controller.create(s, empAuth).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.create(s, null).getStatusCode());

        Shift badName = new Shift();
        badName.setName("A");
        assertEquals(HttpStatus.BAD_REQUEST, controller.create(badName, hrAuth).getStatusCode());

        Shift sameTimes = new Shift();
        sameTimes.setName("SameTime");
        sameTimes.setStartTime(LocalTime.of(9, 0));
        sameTimes.setEndTime(LocalTime.of(9, 0));
        sameTimes.setBreakDurationMinutes(30);
        assertEquals(HttpStatus.BAD_REQUEST, controller.create(sameTimes, hrAuth).getStatusCode());

        Shift badBreak = validShift("LongBreak");
        badBreak.setBreakDurationMinutes(900);
        assertEquals(HttpStatus.BAD_REQUEST, controller.create(badBreak, hrAuth).getStatusCode());

        when(shiftRepository.existsByNameIgnoreCase("General")).thenReturn(false);
        when(shiftRepository.save(any(Shift.class))).thenAnswer(inv -> {
            Shift saved = inv.getArgument(0);
            saved.setId(3L);
            return saved;
        });

        ResponseEntity<?> created = controller.create(s, hrAuth);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals(15, ((Shift) created.getBody()).getGracePeriodMinutes());

        when(shiftRepository.existsByNameIgnoreCase("General")).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, controller.create(validShift("General"), hrAuth).getStatusCode());

        assertEquals(HttpStatus.NOT_FOUND, controller.update(99L, validShift("Night"), hrAuth).getStatusCode());

        Shift existing = validShift("General");
        existing.setId(3L);
        when(shiftRepository.findById(3L)).thenReturn(Optional.of(existing));
        when(shiftRepository.existsByNameIgnoreCaseAndIdNot("Night Shift", 3L)).thenReturn(false);
        Shift night = new Shift();
        night.setName("Night Shift");
        night.setStartTime(LocalTime.of(22, 0));
        night.setEndTime(LocalTime.of(6, 0));
        night.setBreakDurationMinutes(45);
        night.setGracePeriodMinutes(10);
        assertEquals(HttpStatus.OK, controller.update(3L, night, hrAuth).getStatusCode());

        assertEquals(HttpStatus.NOT_FOUND, controller.delete(99L, hrAuth).getStatusCode());
        when(shiftRepository.existsById(3L)).thenReturn(true);
        doThrow(new DataIntegrityViolationException("in use")).when(shiftRepository).deleteById(3L);
        assertEquals(HttpStatus.CONFLICT, controller.delete(3L, hrAuth).getStatusCode());

        reset(shiftRepository);
        when(shiftRepository.existsById(3L)).thenReturn(true);
        assertEquals(HttpStatus.OK, controller.delete(3L, hrAuth).getStatusCode());
    }
}