package com.casrusil.siierpai.modules.payroll.application.service;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeDetailResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeRequest;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.port.EmployeeRepositoryPort;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.shared.domain.exception.BusinessValidationException;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Alta y edición de empleados y vínculo empleado ↔ usuario (B15).
 *
 * <p>Antes los empleados solo se podían crear por SQL y no había forma de vincularlos
 * a un usuario, así que {@code /employee} siempre decía "Tu usuario no está vinculado
 * a una ficha de empleado".</p>
 *
 * <p>Reglas:
 * <ul>
 * <li>La empresa sale del JWT; un empleado de otra empresa responde 404.</li>
 * <li>RUT con dígito verificador válido, guardado sin puntos y con guion; único por empresa (409).</li>
 * <li>Solo se vincula un usuario con membresía activa en la empresa (400), y a lo más a un
 * empleado por empresa (409).</li>
 * </ul>
 */
@Service
public class EmployeeManagementService {

    /** AFP soportadas por el cálculo (tasas en legal_parameters, V9) → nombre a guardar. */
    private static final Map<String, String> AFPS = Map.of(
            "CAPITAL", "Capital",
            "CUPRUM", "Cuprum",
            "HABITAT", "Habitat",
            "PLANVITAL", "PlanVital",
            "PROVIDA", "Provida",
            "MODELO", "Modelo",
            "UNO", "Uno");

    private final EmployeeRepositoryPort employees;
    private final CompanyMembershipRepository memberships;

    public EmployeeManagementService(EmployeeRepositoryPort employees, CompanyMembershipRepository memberships) {
        this.employees = employees;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public EmployeeDetailResponse get(CompanyId companyId, Long id) {
        return EmployeeDetailResponse.from(require(companyId, id));
    }

    /** Ficha vinculada al usuario autenticado en la empresa activa (404 si no hay). */
    @Transactional(readOnly = true)
    public EmployeeDetailResponse mine(CompanyId companyId, UUID userId) {
        return employees.findByCompanyIdAndUserId(companyId.value().toString(), userId)
                .map(EmployeeDetailResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Tu usuario no está vinculado a una ficha de empleado"));
    }

    @Transactional
    public EmployeeDetailResponse create(CompanyId companyId, EmployeeRequest request) {
        Employee employee = Employee.builder().companyId(companyId.value().toString()).build();
        apply(employee, request);
        ensureUniqueRut(companyId, employee.getRut(), null);
        if (request.userId() != null) {
            ensureLinkable(companyId, request.userId(), null);
            employee.setUserId(request.userId());
        }
        return EmployeeDetailResponse.from(employees.save(employee));
    }

    /**
     * Reemplaza los datos del empleado. {@code userId} en la petición vincula a ese usuario;
     * si viene vacío se conserva el vínculo actual (para desvincular está
     * {@link #unlinkUser(CompanyId, Long)}).
     */
    @Transactional
    public EmployeeDetailResponse update(CompanyId companyId, Long id, EmployeeRequest request) {
        Employee employee = require(companyId, id);
        apply(employee, request);
        ensureUniqueRut(companyId, employee.getRut(), id);
        if (request.userId() != null && !request.userId().equals(employee.getUserId())) {
            ensureLinkable(companyId, request.userId(), id);
            employee.setUserId(request.userId());
        }
        return EmployeeDetailResponse.from(employees.save(employee));
    }

    @Transactional
    public EmployeeDetailResponse linkUser(CompanyId companyId, Long id, UUID userId) {
        Employee employee = require(companyId, id);
        if (!userId.equals(employee.getUserId())) {
            ensureLinkable(companyId, userId, id);
            employee.setUserId(userId);
            employee = employees.save(employee);
        }
        return EmployeeDetailResponse.from(employee);
    }

    @Transactional
    public EmployeeDetailResponse unlinkUser(CompanyId companyId, Long id) {
        Employee employee = require(companyId, id);
        if (employee.getUserId() != null) {
            employee.setUserId(null);
            employee = employees.save(employee);
        }
        return EmployeeDetailResponse.from(employee);
    }

    private Employee require(CompanyId companyId, Long id) {
        return employees.findByIdAndCompanyId(id, companyId.value().toString())
                .orElseThrow(() -> new ResourceNotFoundException("Empleado no encontrado"));
    }

    private void apply(Employee e, EmployeeRequest r) {
        e.setRut(normalizeRut(r.rut()));
        e.setFullName(r.fullName().trim());
        e.setBaseSalary(r.baseSalary());
        e.setAfp(normalizeAfp(r.afp()));
        e.setHealthSystem(r.healthSystem().trim());
        e.setIsaprePlanUf(r.isaprePlanUf());
        e.setFamilyLoads(r.familyLoads() == null ? 0 : r.familyLoads());
        e.setContractType(normalizeContract(r.contractType()));
        e.setHireDate(r.hireDate());
        e.setGender(r.gender() == null || r.gender().isBlank() ? null : r.gender().trim().toUpperCase(Locale.ROOT));
        e.setWeeklyHours(r.weeklyHours());
        e.setMealAllowance(r.mealAllowance());
        e.setTransportAllowance(r.transportAllowance());
    }

    private void ensureUniqueRut(CompanyId companyId, String rut, Long selfId) {
        boolean taken = employees.findAllByCompanyId(companyId.value().toString()).stream()
                .anyMatch(other -> !other.getId().equals(selfId) && rut.equals(normalizeRutLenient(other.getRut())));
        if (taken) {
            throw new IllegalStateException("Ya existe un empleado con el RUT " + rut + " en esta empresa");
        }
    }

    private void ensureLinkable(CompanyId companyId, UUID userId, Long selfId) {
        if (memberships.findEffectiveRole(new UserId(userId), companyId).isEmpty()) {
            throw new BusinessValidationException("El usuario no es miembro activo de esta empresa");
        }
        employees.findByCompanyIdAndUserId(companyId.value().toString(), userId)
                .filter(other -> !other.getId().equals(selfId))
                .ifPresent(other -> {
                    throw new IllegalStateException("Ese usuario ya está vinculado a otro empleado de esta empresa");
                });
    }

    /** RUT sin puntos, con guion, DV en mayúscula y sin ceros iniciales; 400 si el DV no cuadra. */
    static String normalizeRut(String raw) {
        String clean = raw == null ? "" : raw.replace(".", "").replace("-", "").replace(" ", "")
                .toUpperCase(Locale.ROOT).replaceFirst("^0+", "");
        if (!clean.matches("\\d{1,8}[0-9K]")) {
            throw new BusinessValidationException("RUT inválido: " + raw);
        }
        String body = clean.substring(0, clean.length() - 1);
        char dv = clean.charAt(clean.length() - 1);
        if (dv != verifierDigit(body)) {
            throw new BusinessValidationException("RUT inválido (dígito verificador): " + raw);
        }
        return body + "-" + dv;
    }

    /** Igual que {@link #normalizeRut} pero sin validar (para comparar con datos antiguos). */
    private static String normalizeRutLenient(String raw) {
        if (raw == null) {
            return "";
        }
        String clean = raw.replace(".", "").replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT)
                .replaceFirst("^0+", "");
        return clean.length() < 2 ? clean : clean.substring(0, clean.length() - 1) + "-" + clean.charAt(clean.length() - 1);
    }

    static char verifierDigit(String body) {
        int sum = 0;
        int factor = 2;
        for (int i = body.length() - 1; i >= 0; i--) {
            sum += (body.charAt(i) - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int r = 11 - (sum % 11);
        return r == 11 ? '0' : r == 10 ? 'K' : (char) ('0' + r);
    }

    static String normalizeAfp(String raw) {
        String name = AFPS.get(LegalParameterCode.normalizeAfp(raw));
        if (name == null) {
            throw new BusinessValidationException("AFP no soportada: " + raw
                    + " (Capital, Cuprum, Habitat, PlanVital, Provida, Modelo o Uno)");
        }
        return name;
    }

    static String normalizeContract(String raw) {
        if (raw == null || raw.isBlank()) {
            return "INDEFINIDO";
        }
        String n = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return switch (n) {
            case "INDEFINIDO", "PLAZO_FIJO", "CASA_PARTICULAR" -> n;
            default -> throw new BusinessValidationException("Tipo de contrato no soportado: " + raw
                    + " (INDEFINIDO, PLAZO_FIJO o CASA_PARTICULAR)");
        };
    }
}
