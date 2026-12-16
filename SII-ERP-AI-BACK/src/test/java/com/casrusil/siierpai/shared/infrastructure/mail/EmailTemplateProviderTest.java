package com.casrusil.siierpai.shared.infrastructure.mail;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplateProviderTest {

    private final EmailTemplateProvider provider = new EmailTemplateProvider();

    @Test
    void escapaElNombreDeLaEmpresaYDelInvitador() {
        String html = provider.getInvitationTemplate("https://app/register?token=t",
                "<a href=\"https://phishing\">Banco</a>", "76086428-5", null, "<script>x</script>");

        assertThat(html).doesNotContain("<a href=\"https://phishing\">")
                .doesNotContain("<script>")
                .contains("&lt;a href=");
    }

    @Test
    void ignoraLogosQueNoSonHttps() {
        String html = provider.getInvitationTemplate("https://app/register?token=t", "Empresa", "76086428-5",
                "javascript:alert(1)", "Ana");

        assertThat(html).doesNotContain("javascript:").doesNotContain("<img");
    }
}
