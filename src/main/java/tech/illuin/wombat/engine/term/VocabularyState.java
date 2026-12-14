package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.Vocabulary;

import java.time.Instant;
import java.util.Map;

/**
 * A vocabulary a module declares, with what the catalog holds of it.
 *
 * @param vocabulary  the vocabulary, e.g. {@code ecologits}
 * @param module      the full name of the module declaring it; null for the wombat vocabulary, which the reconciliation
 *                    generates
 * @param total       how many terms it lists, none before its first listing
 * @param counts      how many terms it lists of each term format, e.g. {@code model-id}
 * @param refreshedAt when its terms were last listed, null before
 * @param failedAt    when its latest listing failed, its previous terms being kept; null when it succeeded
 * @param error       why its latest listing failed, null when it succeeded
 */
public record VocabularyState(
    Vocabulary vocabulary,
    String module,
    long total,
    Map<String, Long> counts,
    Instant refreshedAt,
    Instant failedAt,
    String error
) {}
