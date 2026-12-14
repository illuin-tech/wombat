package tech.illuin.wombat.engine.term.reconciliation.result;

import tech.illuin.wombat.core.term.VariantRelation;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A wombat term the run mints, with the terms linked to it. A top anchor may hold variant anchors, one level only: its
 * snapshots and the copies several vocabularies list.
 */
public final class Anchor
{
    /** Its key in the wombat vocabulary, which the rules may change until the run is over */
    public String key;
    public final String name;
    /** For a variant anchor, its relation to the top anchor, e.g. {@code snapshot}; null for a top anchor */
    public final VariantRelation relation;
    /** For a variant anchor, the id of the rule that placed it under the top anchor; null for a top anchor */
    public final String rule;
    public final List<Link> members;
    public final List<Anchor> children;

    public Anchor(String key, String name, VariantRelation relation)
    {
        this(key, name, relation, null);
    }

    public Anchor(String key, String name, VariantRelation relation, String rule)
    {
        this.key = key;
        this.name = name;
        this.relation = relation;
        this.rule = rule;
        this.members = new ArrayList<>();
        this.children = new ArrayList<>();
    }

    /**
     * @return its links, then those of its variant anchors
     */
    public Stream<Link> allLinks()
    {
        return Stream.concat(this.members.stream(), this.children.stream().flatMap(child -> child.members.stream()));
    }

    /**
     * @return the terms linked to it as the same thing
     */
    public List<String> same()
    {
        return this.members.stream().filter(Link::same).map(Link::term).toList();
    }

    @Override
    public String toString()
    {
        return this.key;
    }
}
