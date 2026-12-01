import { useQuery } from '@tanstack/react-query';
import { httpStatusOf } from '@/lib/api';
import { employeeService } from '../services/employee.service';

export const useMyPayslips = () => {
    return useQuery({
        queryKey: ['employee-payslips'],
        queryFn: employeeService.getMyPayslips,
        // Un 404 (usuario sin ficha de empleado) no se arregla reintentando.
        retry: (failureCount, error) => httpStatusOf(error) !== 404 && failureCount < 2,
    });
};
