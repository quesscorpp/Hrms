package com.hrms.backend.mapper;

import com.hrms.backend.dto.EmployeeDTO;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.junit.jupiter.api.Assertions.*;

/** S-FE1 (Srilekha): plain unit tests, no Spring context and no database. */
class EmployeeMapperTest {

    private final EmployeeMapper mapper = Mappers.getMapper(EmployeeMapper.class);
    private final EmployeeDtoAssembler assembler = new EmployeeDtoAssembler(mapper);

    private Employee sample() {
        Employee e = new Employee();
        e.setFirstName("Asha");
        e.setLastName("Rao");
        e.setEmail("asha@hrms.com");
        e.setDepartment("Engineering");
        e.setPanNumber("ABCDE1234F");
        e.setAadhaarNumber("123412341234");
        e.setUanNumber("100200300400");
        e.setBankAccountNumber("9876543210123");
        e.setIfscCode("HDFC0001234");
        Organization o = new Organization();
        o.setName("Acme");
        e.setOrganization(o);
        return e;
    }

    private UsernamePasswordAuthenticationToken auth(String email, String role) {
        return new UsernamePasswordAuthenticationToken(email, "x", java.util.List.of(new SimpleGrantedAuthority(role)));
    }

    @Test
    void fullDtoKeepsRealValues() {
        EmployeeDTO d = mapper.toFullDto(sample());
        assertEquals("ABCDE1234F", d.panNumber());
        assertEquals("9876543210123", d.bankAccountNumber());
        assertEquals("9876543210123", d.accountNumber());
        assertEquals("Acme", d.organization().name());
        assertFalse(d.masked());
    }

    @Test
    void maskedDtoHidesSensitiveFieldsOnly() {
        EmployeeDTO d = mapper.toMaskedDto(sample());
        assertEquals("XXXXXX234F", d.panNumber());
        assertEquals("XXXX-XXXX-1234", d.aadhaarNumber());
        assertEquals("XXXXXXXXX0123", d.bankAccountNumber());
        assertEquals("XXXXXXXXX0123", d.accountNumber());
        assertEquals("XXXXXXX1234", d.ifscCode());
        // ordinary fields are NOT masked
        assertEquals("Asha", d.firstName());
        assertEquals("asha@hrms.com", d.email());
        assertEquals("Engineering", d.department());
        assertTrue(d.masked());
    }

    @Test
    void assemblerPicksViewByRole() {
        Employee e = sample();
        assertFalse(assembler.toDto(e, auth("hr@hrms.com", "ROLE_HR_ADMIN")).masked());
        assertFalse(assembler.toDto(e, auth("super@hrms.com", "ROLE_SUPER_ADMIN")).masked());
        assertFalse(assembler.toDto(e, auth("ASHA@hrms.com", "ROLE_EMPLOYEE")).masked());   // own record
        assertTrue(assembler.toDto(e, auth("other@hrms.com", "ROLE_EMPLOYEE")).masked());
        assertTrue(assembler.toDto(e, auth("m@hrms.com", "ROLE_MANAGER")).masked());
        assertTrue(assembler.toDto(e, auth("f@hrms.com", "ROLE_FINANCE_ADMIN")).masked());
        assertTrue(assembler.toDto(e, null).masked());
    }

    @Test
    void maskingUtilRules() {
        assertNull(MaskingUtil.maskKeepLast4(null));
        assertEquals("XXX", MaskingUtil.maskKeepLast4("123"));
        assertEquals("XXXX-XXXX-9012", MaskingUtil.maskAadhaar("123456789012"));
        assertTrue(MaskingUtil.isMasked("XXXX-XXXX-1234"));
        assertTrue(MaskingUtil.isMasked("****1234"));
        assertFalse(MaskingUtil.isMasked("ABCDE1234F"));
    }

    @Test
    void maskedValuesSentBackAreDropped() {
        Employee in = new Employee();
        in.setPanNumber("XXXXXX234F");
        in.setBankAccountNumber("XXXXXXXXX0123");
        in.setIfscCode("HDFC0001234");
        MaskingUtil.stripMaskedFields(in);
        assertNull(in.getPanNumber());
        assertNull(in.getBankAccountNumber());
        assertEquals("HDFC0001234", in.getIfscCode());
    }
}
