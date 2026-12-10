package com.hrms.backend.mapper;

import com.hrms.backend.dto.EmployeeDTO;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.entity.Shift;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;

/**
 * S-FE1: Employee entity -> EmployeeDTO.
 *
 * MapStruct knows nothing about the logged-in user, so there are two methods:
 *   toFullDto   - nothing masked (HR_ADMIN, SUPER_ADMIN, or the employee's own record)
 *   toMaskedDto - sensitive fields masked (everybody else)
 * {@link EmployeeDtoAssembler} picks the right one.
 *
 * The masking helpers are @Named default methods on purpose: a plain String-to-String
 * method would be applied by MapStruct to EVERY String field.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface EmployeeMapper {

    @Mapping(target = "accountNumber", source = "bankAccountNumber")
    @Mapping(target = "masked", constant = "false")
    EmployeeDTO toFullDto(Employee employee);

    @Mapping(target = "panNumber", source = "panNumber", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "aadhaarNumber", source = "aadhaarNumber", qualifiedByName = "maskAadhaar")
    @Mapping(target = "uanNumber", source = "uanNumber", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "pfNumber", source = "pfNumber", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "esiNumber", source = "esiNumber", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "bankAccountNumber", source = "bankAccountNumber", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "accountNumber", source = "bankAccountNumber", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "ifscCode", source = "ifscCode", qualifiedByName = "maskKeepLast4")
    @Mapping(target = "masked", constant = "true")
    EmployeeDTO toMaskedDto(Employee employee);

    EmployeeDTO.OrganizationRef toOrganizationRef(Organization organization);

    EmployeeDTO.ShiftRef toShiftRef(Shift shift);

    @Named("maskKeepLast4")
    default String maskKeepLast4(String value) {
        return MaskingUtil.maskKeepLast4(value);
    }

    @Named("maskAadhaar")
    default String maskAadhaar(String value) {
        return MaskingUtil.maskAadhaar(value);
    }
}
