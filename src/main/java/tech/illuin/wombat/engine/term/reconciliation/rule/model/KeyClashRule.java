package tech.illuin.wombat.engine.term.reconciliation.rule.model;

import tech.illuin.wombat.engine.term.reconciliation.RuleInfo;
import tech.illuin.wombat.engine.term.reconciliation.RunContext;
import tech.illuin.wombat.engine.term.reconciliation.TermRule;
import tech.illuin.wombat.engine.term.reconciliation.result.Anchor;
import tech.illuin.wombat.engine.term.reconciliation.result.Flag.Severity;
import tech.illuin.wombat.engine.term.reconciliation.result.Link;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A2: wombat terms whose keys normalise alike once every rule has keyed them, groups a veto kept apart, are keyed with
 * their author ({@code qwen/qwen3-8b}), and a number when that is not enough. It runs once the link rules are done,
 * since some key an anchor again (L2) or mint one (L5, L6), and an anchor's links give its author.
 */
public final class KeyClashRule implements TermRule
{
    private static final RuleInfo INFO = new RuleInfo("A2", "Key clash",
        "Wombat terms whose keys normalise alike once every rule has keyed them (groups split by a veto) are keyed with their author.");

    @Override
    public RuleInfo info()
    {
        return INFO;
    }

    @Override
    public void apply(RunContext context)
    {
        for (var clash : context.anchors.stream()
            .flatMap(top -> Stream.concat(Stream.of(top), top.children.stream()))
            .collect(Collectors.groupingBy(anchor -> anchor.key.replace('.', '-'), LinkedHashMap::new, Collectors.toList()))
            .entrySet())
        {
            List<Anchor> anchors = clash.getValue();
            if (anchors.size() < 2)
                continue;
            for (int n = 0; n < anchors.size(); n++)
            {
                Anchor anchor = anchors.get(n);
                anchor.key = author(anchor) + "/" + anchor.key;
                String key = anchor.key;
                if (anchors.subList(0, n).stream().anyMatch(other -> other.key.equals(key)))
                    anchor.key += "-" + (n + 1);
            }
            context.flag(INFO.id(), "Key clash", Severity.WARN, anchors.size() + " groups normalise to " + clash.getKey() + ": keyed with their author",
                List.of(), anchors.stream().map(anchor -> anchor.key).toList());
        }
    }

    /* the author of its first term keyed author/name, else the vocabulary of its first term */
    private static String author(Anchor anchor)
    {
        List<String> terms = anchor.allLinks().map(Link::term).toList();
        return terms.stream()
            .map(term -> term.split(":", -1))
            .filter(parts -> parts.length > 1 && parts[1].contains("/"))
            .map(parts -> parts[1].split("/")[0].toLowerCase(Locale.ROOT))
            .findFirst()
            .orElseGet(() -> terms.getFirst().split(":")[0]);
    }
}
