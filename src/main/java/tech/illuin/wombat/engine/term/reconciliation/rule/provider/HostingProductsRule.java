package tech.illuin.wombat.engine.term.reconciliation.rule.provider;

import tech.illuin.wombat.engine.term.reconciliation.Candidate;
import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.Stage;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.tools.ProviderKeys;

import java.util.Map;

/**
 * P1: a provider that is a hosting product of another ({@code amazon-bedrock} of {@code amazon}) is set aside, and
 * linked as its variant (P6).
 */
public final class HostingProductsRule implements TermRule
{
    private final Map<String, String> products;

    private static final RuleInfo INFO = new RuleInfo("P1", Stage.SORT, "Hosting products",
        "A provider key in the products is a hosting product of another provider (amazon-bedrock of amazon): set aside, linked as its variant (P6).");

    /** Provider keys that are a hosting product of another provider, with its key */
    public static final Map<String, String> PRODUCTS = Map.of(
        "amazon-bedrock", "amazon",
        "azure-ai", "microsoft",
        "google-ai-studio", "google",
        "alibaba-model-studio", "alibaba",
        "ibm-watsonx", "ibm",
        "cloudflare-workers-ai", "cloudflare"
    );

    public HostingProductsRule()
    {
        this(PRODUCTS);
    }

    /**
     * @param products a product's key with its provider's
     */
    public HostingProductsRule(Map<String, String> products)
    {
        this.products = Map.copyOf(products);
    }

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public Map<String, Object> settings()
    {
        return Map.of("products", this.products);
    }

    @Override
    public void apply(RunContext context)
    {
        ProviderState providers = context.state(ProviderState.class);
        for (Candidate term : context.pending)
        {
            String provider = this.products.get(ProviderKeys.normalised(term.key()));
            if (provider == null)
            {
                context.roots.add(term);
                continue;
            }
            providers.products.add(Map.entry(term, provider));
            context.hit(INFO.id(), term.term(), "product of " + provider);
        }
        context.pending = context.roots;
    }
}
