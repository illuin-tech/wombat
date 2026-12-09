package tech.illuin.wombat.engine.term.reconciliation;

/**
 * The stages of a pipeline, in the order they run: a pipeline puts each of its rules in one.
 */
public enum Stage
{
    SORT("Sort", "Set aside terms that are not models of their own: routers, moving aliases, tiers, offerings and copies."),
    GUARD("Guard", "Keep terms apart when their details show they are different models."),
    GROUP("Group", "Group the terms that name the same model."),
    ANCHOR("Anchor", "Create a wombat term for each group found in enough vocabularies."),
    LINK("Link", "Match each term to its wombat term, as the same model or a variant."),
    CHECK("Check", "Flag anything worth a closer look."),
    ;

    private final String label;
    private final String description;

    Stage(String label, String description)
    {
        this.label = label;
        this.description = description;
    }

    public String label()
    {
        return this.label;
    }

    public String description()
    {
        return this.description;
    }
}
