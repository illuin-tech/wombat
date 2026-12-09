package tech.illuin.wombat.engine.term.report;

import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.persistence.TermLinkEntity;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag;
import tech.illuin.wombat.engine.term.reconciliation.result.PlacedBy;

import java.util.List;

/**
 * A top anchor's graph: its wombat term, its variant anchors, their listed terms and the links between them.
 *
 * @param root  the top anchor's wombat term
 * @param nodes the wombat terms and listed terms, the root first
 * @param edges each term's link to its wombat term, a variant anchor's to the root included
 * @param flags the latest run's flags about the anchors or terms
 */
public record GraphResponse(String root, List<GraphNode> nodes, List<GraphEdge> edges, List<Flag> flags)
{
    /**
     * @param term       as written
     * @param vocabulary its vocabulary
     * @param key        its key
     * @param name       its name, null when none
     * @param anchor     whether it is a wombat term
     */
    public record GraphNode(String term, String vocabulary, String key, String name, boolean anchor)
    {
        public static GraphNode of(TermEntry entry)
        {
            return new GraphNode(
                entry.term().value(),
                entry.term().vocabulary().prefix(),
                entry.term().key(),
                entry.name(),
                entry.term().vocabulary().equals(Vocabulary.WOMBAT)
            );
        }
    }

    /**
     * @param term     the linked term
     * @param head     the wombat term it links to
     * @param kind     {@code same} or {@code variant}
     * @param relation a variant's relation, null for the same thing
     * @param placedBy the rules that placed it, the one that joined its term to its group first
     */
    public record GraphEdge(String term, String head, String kind, String relation, List<PlacedBy> placedBy)
    {
        public static GraphEdge of(TermLinkEntity link)
        {
            return new GraphEdge(link.term, link.head, link.kind, link.relation, PlacedBy.read(link.reason));
        }
    }
}
