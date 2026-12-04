package tech.illuin.wombat.engine.term;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.Referential;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.TermResolver;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogTermResolverTest
{
    private static final Vocabulary OPENROUTER = Vocabulary.of("openrouter");
    private static final TermEntry SONNET = new TermEntry(ModelId.of(OPENROUTER, "anthropic/claude-4.5-sonnet-20250929"), "Anthropic: Claude Sonnet 4.5", Map.of("router", MetadataValue.flag(false)));

    @Test
    void entry_isWhatTheCatalogHolds_asOfItsLastRefresh()
    {
        TermCatalog catalog = new TermCatalog(Map.of("llm-openrouter", referential()));
        CatalogTermResolver resolver = new CatalogTermResolver(() -> catalog);

        assertTrue(resolver.entry(SONNET.term()).isEmpty());
        catalog.refresh();
        assertEquals(Optional.of(SONNET), resolver.entry(SONNET.term()));
        assertTrue(resolver.entry(ModelId.of("anthropic/claude-4.5-sonnet-20250929")).isEmpty());
    }

    @Test
    void resolve_translatesAsDirectDoes()
    {
        ModelId model = ModelId.of("anthropic:claude-sonnet-4-5");

        assertEquals(TermResolver.DIRECT.resolve(model, OPENROUTER), new CatalogTermResolver(() -> null).resolve(model, OPENROUTER));
    }

    private static Referential referential()
    {
        return new Referential()
        {
            @Override
            public Vocabulary vocabulary()
            {
                return OPENROUTER;
            }

            @Override
            public List<TermEntry> entries()
            {
                return List.of(SONNET);
            }
        };
    }
}
