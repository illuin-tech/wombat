package tech.illuin.wombat.engine.term.report;

import java.util.List;

/**
 * @param total how many runs there are
 * @param runs  the page asked for, latest first
 */
public record HistoryResponse(long total, List<RunResponse> runs) {}
