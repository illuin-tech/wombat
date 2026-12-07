package tech.illuin.wombat.engine.term;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TermEntryResponseTest
{
    @Test
    void of_servesTheTermWithItsFormatVocabularyKeyNameHeadAndMetadata() throws Exception
    {
        TermEntry entry = new TermEntry(ModelId.of(Vocabulary.of("ecologits"), "llama3:8b"), "Llama 3 8B", Map.of("architecture", MetadataValue.text("dense")));

        assertEquals(
            "{\"format\":\"model-id\",\"term\":\"ecologits:llama3:8b\",\"vocabulary\":\"ecologits\",\"key\":\"llama3:8b\",\"name\":\"Llama 3 8B\",\"head\":\"llama3-8b\",\"metadata\":{\"architecture\":{\"type\":\"text\",\"value\":\"dense\"}}}",
            new ObjectMapper().writeValueAsString(TermEntryResponse.of(entry, "llama3-8b"))
        );
    }
}
