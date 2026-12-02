package com.casrusil.siierpai.modules.period_close.domain.dto;

import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class PeriodAuditResponse {
    private String period;
    /** Observaciones que impiden cerrar. */
    private List<String> issuesFound;
    /** Observaciones informativas que no bloquean el cierre. */
    private List<String> warnings;
    private boolean readyToClose;
    private String aiRecommendation;
}
