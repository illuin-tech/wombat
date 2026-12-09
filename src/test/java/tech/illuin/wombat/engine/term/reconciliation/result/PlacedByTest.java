package tech.illuin.wombat.engine.term.reconciliation.result;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlacedByTest
{
    @Test
    void readsBackWhatItWrites_eachRuleWithWhatItSays()
    {
        List<PlacedBy> placed = List.of(new PlacedBy("R1", "huggingface-id Qwen/Qwen3-32B"), new PlacedBy("L4", ""));

        assertEquals("R1 huggingface-id Qwen/Qwen3-32B · L4", PlacedBy.write(placed));
        assertEquals(placed, PlacedBy.read(PlacedBy.write(placed)));
    }

    @Test
    void readsNoRule_outOfABlankReason()
    {
        assertEquals(List.of(), PlacedBy.read(null));
        assertEquals(List.of(), PlacedBy.read(" "));
    }
}
