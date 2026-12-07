package com.casrusil.siierpai.modules.fees.application.service;

import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.support.DatedLegalParameters;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.time.Instant;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FeeReceiptServiceTest {

    private final StubFeeReceiptRepository repository = new StubFeeReceiptRepository();
    private final FeeReceiptParser parser = mock(FeeReceiptParser.class);
    private final CompanyRepository companyRepository = mock(CompanyRepository.class);
    private final FeeReceiptService service = new FeeReceiptService(
            repository,
            parser,
            companyRepository,
            DatedLegalParameters.taxRatesAsSeeded());

    /** Un caso por año cargado en V9/V14 (SII, destacado aumento_gradual y PF 001_140_7297). */
    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "2020-01-01, 0.1075", "2021-06-30, 0.115", "2022-12-31, 0.1225", "2023-05-15, 0.13",
            "2024-07-01, 0.1375", "2025-12-31, 0.145", "2026-01-01, 0.1525", "2027-03-03, 0.16",
            "2028-03-03, 0.17" })
    void retentionRate_seLeeDeLegalParametersSegunFechaDeEmision(LocalDate issueDate, BigDecimal expected) {
        assertEquals(0, expected.compareTo(service.retentionRate(issueDate)));
    }

    @Test
    void retentionRate_anoFueraDeRango_422() {
        // 2019 no se cargó (sin fuente oficial con la tasa de ese año): 422.
        assertThrows(LegalParameterMissingException.class, () -> service.retentionRate(LocalDate.of(2019, 12, 31)));
    }

    @Test
    void importFromCsv_boletaDeAnoSinTasa_responde422YNoGuarda() throws Exception {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(new Company(companyId, "76123456-7",
                "Empresa SpA", "a@b.cl", true, Instant.now(), null, null, null, null, true, null, null, null)));
        when(parser.parseWithErrors(any(), eq(companyId))).thenReturn(new FeeReceiptParser.ParseResult(
                List.of(receipt(companyId, 9L, LocalDate.of(2019, 5, 1))), List.of()));

        assertThrows(LegalParameterMissingException.class,
                () -> service.importFromCsv(new ByteArrayInputStream(new byte[0]), companyId));
        assertTrue(repository.all.isEmpty());
    }

    @Test
    void listFees_withoutYear_returnsAllOrderedByDateAndFolioDesc() {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        repository.all = List.of(
                receipt(companyId, 1L, LocalDate.of(2025, 12, 31)),
                receipt(companyId, 2L, LocalDate.of(2026, 1, 31)),
                receipt(companyId, 3L, LocalDate.of(2026, 1, 31)));

        List<FeeReceipt> result = service.listFees(companyId, null);

        assertEquals(List.of(3L, 2L, 1L), result.stream().map(FeeReceipt::getFolio).toList());
    }

    @Test
    void listFees_withYear_filtersByIssueYear() {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        repository.byYear = List.of(receipt(companyId, 7L, LocalDate.of(2026, 5, 10)));

        List<FeeReceipt> result = service.listFees(companyId, 2026);

        assertEquals(1, result.size());
        assertEquals(7L, result.get(0).getFolio());
        assertEquals(2026, repository.requestedYear);
    }

    private static FeeReceipt receipt(CompanyId companyId, Long folio, LocalDate issueDate) {
        return new FeeReceipt(
                UUID.randomUUID(),
                companyId,
                folio,
                "11111111-1",
                "22222222-2",
                "Prestador de prueba",
                issueDate,
                new BigDecimal("1000000.00"),
                new BigDecimal("152500.00"),
                new BigDecimal("847500.00"),
                FeeReceipt.Status.VALID);
    }

    static class StubFeeReceiptRepository implements FeeReceiptRepository {
        List<FeeReceipt> all = new ArrayList<>();
        List<FeeReceipt> byYear = new ArrayList<>();
        Integer requestedYear;

        @Override
        public void save(FeeReceipt feeReceipt) {
            all.add(feeReceipt);
        }

        @Override
        public void saveAll(List<FeeReceipt> feeReceipts) {
            all.addAll(feeReceipts);
        }

        @Override
        public List<FeeReceipt> findByCompanyId(CompanyId companyId) {
            return all;
        }

        @Override
        public List<FeeReceipt> findByCompanyIdAndIssueDateBetween(CompanyId companyId, LocalDate startDate,
                LocalDate endDate) {
            return all;
        }

        @Override
        public List<FeeReceipt> findByCompanyIdAndYear(CompanyId companyId, int year) {
            requestedYear = year;
            return byYear;
        }

        @Override
        public Optional<FeeReceipt> findByCompanyIdAndFolioAndIssuerRut(CompanyId companyId, Long folio,
                String issuerRut) {
            return Optional.empty();
        }
    }
}
