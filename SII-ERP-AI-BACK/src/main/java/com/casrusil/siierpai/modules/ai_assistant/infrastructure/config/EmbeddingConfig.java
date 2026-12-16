package com.casrusil.siierpai.modules.ai_assistant.infrastructure.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import javax.sql.DataSource;

/**
 * Embeddings y almacén vectorial para el RAG.
 *
 * <p>Hay un solo bean {@code EmbeddingStore}. Antes había dos clases que lo declaraban
 * (esta y PgVectorConfig): en desarrollo con el RAG activo chocaban por el nombre y la
 * aplicación no arrancaba, y en producción se inyectaba el almacén en memoria aunque
 * existiera el de pgvector, así que los documentos se perdían en cada reinicio.
 *
 * <ul>
 * <li>Perfil {@code prod} con {@code langchain4j.rag.enabled=true}: pgvector (tabla {@code embeddings}).</li>
 * <li>Cualquier otro caso: en memoria.</li>
 * </ul>
 *
 * <p>El modelo all-MiniLM-L6-v2 produce vectores de 384 dimensiones; la tabla usa esa dimensión.
 */
@Configuration
public class EmbeddingConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingConfig.class);
    static final int DIMENSION = 384;

    @Bean
    @Lazy
    public EmbeddingStore<TextSegment> embeddingStore(Environment environment,
            ObjectProvider<DataSource> dataSource) {
        boolean ragEnabled = environment.getProperty("langchain4j.rag.enabled", Boolean.class, false);
        if (ragEnabled && environment.acceptsProfiles(Profiles.of("prod"))) {
            log.info("RAG: almacén vectorial pgvector (tabla embeddings, {} dimensiones)", DIMENSION);
            return PgVectorEmbeddingStore.datasourceBuilder()
                    .datasource(dataSource.getObject())
                    .table("embeddings")
                    .dimension(DIMENSION)
                    .createTable(true)
                    .dropTableFirst(false)
                    .build();
        }
        return new InMemoryEmbeddingStore<>();
    }

    /**
     * Modelo de embeddings (all-MiniLM-L6-v2, 384 dimensiones). Solo se crea con
     * {@code langchain4j.rag.enabled=true}, porque descarga el modelo ONNX.
     */
    @Bean
    @Lazy
    @ConditionalOnProperty(name = "langchain4j.rag.enabled", havingValue = "true", matchIfMissing = false)
    public EmbeddingModel embeddingModel() {
        return new AllMiniLmL6V2EmbeddingModel();
    }
}
