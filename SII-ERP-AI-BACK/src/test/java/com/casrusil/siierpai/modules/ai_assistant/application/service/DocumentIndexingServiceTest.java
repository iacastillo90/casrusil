package com.casrusil.siierpai.modules.ai_assistant.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.comparison.IsEqualTo;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DocumentIndexingServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;

    @Mock
    private EmbeddingStore<TextSegment> embeddingStore;

    private DocumentIndexingService documentIndexingService;

    @BeforeEach
    void setUp() {
        documentIndexingService = new DocumentIndexingService(embeddingModel, embeddingStore);
    }

    @Test
    void shouldIndexInvoiceSuccessfully() {
        // Given
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        Invoice invoice = createTestInvoice(companyId);
        Embedding embedding = new Embedding(new float[] { 0.1f, 0.2f });

        when(embeddingModel.embed(any(TextSegment.class)))
                .thenReturn(dev.langchain4j.model.output.Response.from(embedding));

        // When
        documentIndexingService.indexInvoice(invoice);

        // Then
        ArgumentCaptor<TextSegment> segmentCaptor = ArgumentCaptor.forClass(TextSegment.class);
        verify(embeddingStore).add(eq(embedding), segmentCaptor.capture());

        TextSegment capturedSegment = segmentCaptor.getValue();
        assertEquals(companyId.value().toString(), capturedSegment.metadata().getString("companyId"));
        assertEquals("invoice", capturedSegment.metadata().getString("type"));
    }

    @Test
    void shouldSearchAndFilterByCompany() {
        // Given
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        String query = "factura";
        Embedding queryEmbedding = new Embedding(new float[] { 0.1f, 0.2f });

        when(embeddingModel.embed(query)).thenReturn(dev.langchain4j.model.output.Response.from(queryEmbedding));

        // Mock search results
        TextSegment segment1 = TextSegment.from("Result 1",
                new dev.langchain4j.data.document.Metadata().put("companyId", companyId.value().toString()));
        TextSegment segment2 = TextSegment.from("Result 2",
                new dev.langchain4j.data.document.Metadata().put("companyId", "other-company-id"));

        EmbeddingMatch<TextSegment> match1 = new EmbeddingMatch<>(0.9, "id1", new Embedding(new float[] { 0.1f }),
                segment1);
        EmbeddingMatch<TextSegment> match2 = new EmbeddingMatch<>(0.8, "id2", new Embedding(new float[] { 0.1f }),
                segment2);

        when(embeddingStore.search(any(EmbeddingSearchRequest.class)))
                .thenReturn(new EmbeddingSearchResult<>(List.of(match1, match2)));

        // When
        List<TextSegment> results = documentIndexingService.search(query, companyId, 10);

        // Then: aunque el store devolviera otra empresa, el resultado queda filtrado
        assertEquals(1, results.size());
        assertEquals("Result 1", results.get(0).text());

        // C06: la consulta usa search(EmbeddingSearchRequest) con el embedding, el top-k
        // y un filtro por la empresa de la sesión; findRelevant ya no se llama.
        ArgumentCaptor<EmbeddingSearchRequest> requestCaptor = ArgumentCaptor.forClass(EmbeddingSearchRequest.class);
        verify(embeddingStore).search(requestCaptor.capture());
        EmbeddingSearchRequest request = requestCaptor.getValue();
        assertEquals(queryEmbedding, request.queryEmbedding());
        assertEquals(10, request.maxResults());
        assertEquals(new IsEqualTo("companyId", companyId.value().toString()), request.filter());
    }

    @Test
    void searchConStoreRealNoDejaQueOtraEmpresaConsumaElTopK() {
        // Store real en memoria: la otra empresa tiene segmentos más parecidos a la consulta.
        InMemoryEmbeddingStore<TextSegment> store = new InMemoryEmbeddingStore<>();
        DocumentIndexingService service = new DocumentIndexingService(embeddingModel, store);
        CompanyId mine = new CompanyId(UUID.randomUUID());
        CompanyId other = new CompanyId(UUID.randomUUID());
        Embedding query = new Embedding(new float[] { 1f, 0f });
        when(embeddingModel.embed("iva")).thenReturn(dev.langchain4j.model.output.Response.from(query));

        for (int i = 0; i < 3; i++) {
            store.add(new Embedding(new float[] { 1f, 0.01f * i }), TextSegment.from("ajeno " + i,
                    new dev.langchain4j.data.document.Metadata().put("companyId", other.value().toString())));
        }
        store.add(new Embedding(new float[] { 0.5f, 0.5f }), TextSegment.from("propio",
                new dev.langchain4j.data.document.Metadata().put("companyId", mine.value().toString())));

        List<TextSegment> results = service.search("iva", mine, 2);

        assertEquals(1, results.size());
        assertEquals("propio", results.get(0).text());
    }

    private Invoice createTestInvoice(CompanyId companyId) {
        return Invoice.create(
                companyId,
                InvoiceType.FACTURA_ELECTRONICA,
                123L,
                "76123456-7",
                "76987654-3",
                LocalDate.now(),
                new BigDecimal("1000"),
                new BigDecimal("190"),
                new BigDecimal("1190"),
                Collections.emptyList());
    }
}
