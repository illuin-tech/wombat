package tech.illuin.wombat.engine.term.reconciliation.tools;

import java.util.HashMap;
import java.util.Map;

/**
 * Groups of terms, by term as written: a group's root is its smallest term, so that the groups don't depend on the
 * order of the unions.
 */
public final class UnionFind
{
    private final Map<String, String> parents = new HashMap<>();

    public String find(String term)
    {
        this.parents.putIfAbsent(term, term);
        String root = term;
        while (!this.parents.get(root).equals(root))
            root = this.parents.get(root);
        this.parents.put(term, root);
        return root;
    }

    public void union(String a, String b)
    {
        String ra = this.find(a);
        String rb = this.find(b);
        if (ra.equals(rb))
            return;
        if (rb.compareTo(ra) < 0)
            this.parents.put(ra, rb);
        else
            this.parents.put(rb, ra);
    }
}
