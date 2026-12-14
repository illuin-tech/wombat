package tech.illuin.wombat.engine.term;

import java.util.List;
import java.util.Map;

/**
 * @param total   how many terms match in all
 * @param entries the matching terms from the offset asked for
 */
public record TermSearchResponse(
    long total,
    List<TermEntryResponse> entries
) {
    /**
     * @param heads the wombat term each term links to, by term as written
     */
    public static TermSearchResponse of(TermPage page, Map<String, String> heads)
    {
        return new TermSearchResponse(page.total(), page.entries().stream().map(entry -> TermEntryResponse.of(entry, heads.get(entry.term().value()))).toList());
    }
}
