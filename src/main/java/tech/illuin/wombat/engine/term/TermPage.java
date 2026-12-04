package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.TermEntry;

import java.util.List;

/**
 * @param total   how many entries match in all
 * @param entries the matching entries of the page asked for
 */
public record TermPage(
    long total,
    List<TermEntry> entries
) {}
