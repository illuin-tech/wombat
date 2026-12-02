package tech.illuin.wombat.engine.term;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.term.Vocabulary;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TermEntryTest
{
    @Test
    void of_servesTheTermWithItsVocabularyAndKey() throws Exception
    {
        assertEquals(
            "{\"term\":\"ecologits:llama3:8b\",\"vocabulary\":\"ecologits\",\"key\":\"llama3:8b\"}",
            new ObjectMapper().writeValueAsString(TermEntry.of(ModelId.of(Vocabulary.of("ecologits"), "llama3:8b")))
        );
    }
}
