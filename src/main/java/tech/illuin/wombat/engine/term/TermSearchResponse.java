package tech.illuin.wombat.engine.term;

import java.util.List;

/**
 * @param total   how many terms match in all
 * @param entries the matching terms from the offset asked for
 */
public record TermSearchResponse(
    long total,
    List<TermEntryResponse> entries
) {
    public static TermSearchResponse of(TermPage page)
    {
        return new TermSearchResponse(page.total(), page.entries().stream().map(TermEntryResponse::of).toList());
    }
}
