package com.casrusil.siierpai.modules.ai_assistant.infrastructure.adapter.in.rest;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeBaseControllerFileNameTest {

    @Test
    void quitaRutasYPuntosParaNoSalirDeLaCarpetaDeLaEmpresa() {
        assertThat(KnowledgeBaseController.safeFileName("../../otra-empresa/secreto.pdf")).isEqualTo("secreto.pdf");
        assertThat(KnowledgeBaseController.safeFileName("C:\\Users\\x\\balance 2026.pdf")).isEqualTo("balance 2026.pdf");
        assertThat(KnowledgeBaseController.safeFileName("..hidden")).isEqualTo("hidden");
        assertThat(KnowledgeBaseController.safeFileName("a<b>|c?.txt")).isEqualTo("a_b__c_.txt");
        assertThat(KnowledgeBaseController.safeFileName("..")).isEqualTo("documento");
        assertThat(KnowledgeBaseController.safeFileName(null)).isEqualTo("documento");
        assertThat(KnowledgeBaseController.safeFileName("x".repeat(300) + ".pdf")).hasSize(120).endsWith(".pdf");
    }
}
