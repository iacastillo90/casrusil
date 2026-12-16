package com.casrusil.siierpai.modules.payroll.application.service;

import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;

import java.util.List;

public interface PayrollUseCase {
    List<EmployeeResponse> listEmployees(String companyId);
    EmployeeResponse createEmployee(EmployeeRequest request, String companyId);
    EmployeeResponse updateEmployee(Long id, EmployeeRequest request, String companyId);
    EmployeeResponse deactivateEmployee(Long id, String companyId);

    List<PayrollPeriodResponse> listPeriods(String companyId);
    PayrollPeriodResponse openPeriod(PayrollPeriodRequest request, String companyId);
    PayrollPeriodResponse closePeriod(PayrollProcessRequest request, String companyId);

    List<PayslipResponse> calculatePayrollForPeriod(PayrollProcessRequest request, String companyId);
    List<PayslipResponse> getPeriodPayslips(PayrollProcessRequest request, String companyId);
    byte[] generatePreviredFile(PayrollProcessRequest request, String companyId);
    byte[] payslipPdf(Long payslipId, String companyId);
    List<PayslipResponse> getEmployeePayslips(String employeeId, String companyId);

    /** Vincula (o desvincula con userId null) la ficha del trabajador con un usuario de la misma empresa. */
    EmployeeResponse linkUser(Long employeeId, String userId, String companyId);

    /** Usuarios activos de la empresa que se pueden vincular a una ficha (solo id, nombre, correo y rol). */
    List<LinkableUser> listLinkableUsers(String companyId);

    record LinkableUser(String id, String fullName, String email, String role) {
    }

    /** Liquidaciones de períodos cerrados del trabajador vinculado al usuario. */
    List<PayslipResponse> myPayslips(String userId, String companyId);

    /** PDF de una liquidación propia de un período cerrado. */
    byte[] myPayslipPdf(Long payslipId, String userId, String companyId);
}
