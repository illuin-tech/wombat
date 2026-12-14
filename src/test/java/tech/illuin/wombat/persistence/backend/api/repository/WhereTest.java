package tech.illuin.wombat.persistence.backend.api.repository;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WhereTest
{
    @Test
    void emptyInputs_addNothing()
    {
        Where where = new Where()
            .and("e.ownerId = :ownerId", "ownerId", null)
            .contains("  ", "e.name")
            .anyOf(List.of());

        assertEquals("1 = 1", where.condition());
        assertEquals(Map.of(), where.parameters());
    }

    @Test
    void contains_matchesEachExpression_withWildcardsTakenLiterally()
    {
        Where where = new Where()
            .and("e.deletedAt IS NULL")
            .contains(" 50%_Off! ", "e.id", "e.name");

        assertEquals("(e.deletedAt IS NULL) AND (LOWER(e.id) LIKE :text1 ESCAPE '!' OR LOWER(e.name) LIKE :text1 ESCAPE '!')", where.condition());
        assertEquals(Map.of("text1", "%50!%!_off!!%"), where.parameters());
    }

    @Test
    void anyOf_joinsTheAlternatives_withTheirJoinsAndParameters()
    {
        Where where = new Where().anyOf(List.of(
            new Where().and("e.disabledAt IS NULL"),
            new Where().join("LEFT JOIN UserEntity owner ON owner.id = e.ownerId").and("owner.name = :name", "name", "Lena")
        ));

        assertEquals("((e.disabledAt IS NULL) OR (owner.name = :name))", where.condition());
        assertEquals("LEFT JOIN UserEntity owner ON owner.id = e.ownerId", where.joins());
        assertEquals(Map.of("name", "Lena"), where.parameters());
    }
}
