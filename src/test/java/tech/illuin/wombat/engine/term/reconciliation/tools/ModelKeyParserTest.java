package tech.illuin.wombat.engine.term.reconciliation.tools;

import org.junit.jupiter.api.Test;
import tech.illuin.wombat.engine.term.reconciliation.tools.ModelKey.KeyDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelKeyParserTest
{
    private static final ModelKeyParser PARSER = ModelKeyParser.DEFAULT;

    @Test
    void parse_cutsTheAuthorAndTheDate_keepingTheDotsInTheShownKey()
    {
        ModelKey key = PARSER.parse("anthropic/claude-4.5-sonnet-20250929");

        assertEquals("claude-4-5-sonnet", key.norm());
        assertEquals("claude-4.5-sonnet", key.shown());
        assertEquals(new KeyDate("20250929", "20250929", null, null), key.date());
        assertFalse(key.moving());
    }

    @Test
    void parse_readsEachDateForm()
    {
        assertEquals("20250929", PARSER.parse("claude-sonnet-4-5-2025-09-29").date().full());
        assertEquals("0428", PARSER.parse("qwen/qwen3-32b-04-28").date().monthDay());
        assertEquals("0731", PARSER.parse("gpt-4o-0731").date().monthDay());
        assertEquals("2512", PARSER.parse("mistralai/ministral-3b-2512").date().yearMonth());
        assertEquals("2503", PARSER.parse("cohere/command-a-03-2025").date().yearMonth());
        /* a year outside 22 to 29 reads as no date: it's a version */
        assertNull(PARSER.parse("llama-3-1405").date());
    }

    @Test
    void parse_setsAMovingAliasApart_andCutsATier()
    {
        ModelKey alias = PARSER.parse("mistral-large-latest");

        assertTrue(alias.moving());
        assertEquals("mistral-large", alias.norm());
        assertEquals("qwen3-32b", PARSER.parse("qwen/qwen3-32b:free").norm());
    }

    @Test
    void sameSnapshot_matchesAPartialDateWithAFullOne_andUndatedKeysTogether()
    {
        assertTrue(PARSER.parse("qwen3-32b-04-28").sameSnapshot(PARSER.parse("qwen3-32b-20250428")));
        assertFalse(PARSER.parse("qwen3-32b-04-28").sameSnapshot(PARSER.parse("qwen3-32b-20250429")));
        assertTrue(PARSER.parse("qwen3-32b").sameSnapshot(PARSER.parse("Qwen3-32B")));
        assertFalse(PARSER.parse("qwen3-32b").sameSnapshot(PARSER.parse("qwen3-32b-2507")));
    }
}
