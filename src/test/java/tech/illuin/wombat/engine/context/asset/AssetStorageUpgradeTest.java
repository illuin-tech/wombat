package tech.illuin.wombat.engine.context.asset;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tech.illuin.wombat.core.asset.AssetIdentity;
import tech.illuin.wombat.engine.context.asset.AssetDefinitions.Parts;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistory;
import tech.illuin.wombat.engine.context.asset.persistence.AssetConfigurationHistoryRepository;
import tech.illuin.wombat.engine.context.asset.persistence.AssetEntity;
import tech.illuin.wombat.engine.module.WombatModuleConfig;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIAsset;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIModule;
import tech.illuin.wombat.module.llm_vertexai.LLMVertexAIProfile;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssetStorageUpgradeTest
{
    private static final JsonMapper MAPPER = new WombatModuleConfig().provideJsonMapper(List.of(new LLMVertexAIModule()));
    private static final AssetDefinitions DEFINITIONS = new AssetDefinitions(MAPPER);
    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00Z");

    private final LLMVertexAIAsset asset = new LLMVertexAIAsset(
        AssetIdentity.of("vertex", "e1", LLMVertexAIModule.TYPE), "https://monitoring.googleapis.com", "projects/p1", null, new LLMVertexAIProfile(500, List.of("gemini"))
    );
    private EntityManager entityManager;
    private AssetConfigurationHistoryRepository configurations;
    private AssetStorageUpgrade upgrade;

    @BeforeEach
    void setUp()
    {
        this.entityManager = mock(EntityManager.class);
        this.configurations = mock(AssetConfigurationHistoryRepository.class);
        this.upgrade = new AssetStorageUpgrade(this.entityManager, this.configurations, DEFINITIONS);
    }

    @Test
    void anAssetStoredWholeHasItsConfigurationMovedToItsHistory_fromItsCreation() throws Exception
    {
        Parts parts = DEFINITIONS.split(this.asset);
        ObjectNode whole = (ObjectNode) MAPPER.readTree(parts.base());
        whole.put("resourceName", "projects/p1");
        AssetEntity entity = this.stored(whole.toString());

        assertEquals(1, this.upgrade.upgrade());

        assertFalse(MAPPER.readTree(entity.base).has("resourceName"));
        ArgumentCaptor<AssetConfigurationHistory> captor = ArgumentCaptor.forClass(AssetConfigurationHistory.class);
        verify(this.configurations).persist(captor.capture());
        assertEquals(MAPPER.readTree(parts.configuration()), MAPPER.readTree(captor.getValue().configuration));
        assertEquals(CREATED, captor.getValue().validFrom);
    }

    @Test
    void anAssetStoredInPartsIsLeftAsIs()
    {
        AssetEntity entity = this.stored(DEFINITIONS.split(this.asset).base());
        String base = entity.base;

        assertEquals(0, this.upgrade.upgrade());

        assertEquals(base, entity.base);
        verify(this.configurations, never()).persist(any(AssetConfigurationHistory.class));
    }

    /* As loaded: its base as stored, and the asset assembled from it */
    @SuppressWarnings("unchecked")
    private AssetEntity stored(String base)
    {
        AssetEntity entity = AssetEntity.from("e1", this.asset);
        entity.base = base;
        entity.createdAt = CREATED;
        TypedQuery<AssetEntity> query = mock(TypedQuery.class);
        when(query.getResultList()).thenReturn(List.of(entity));
        when(this.entityManager.createQuery("FROM AssetEntity", AssetEntity.class)).thenReturn(query);
        return entity;
    }
}
