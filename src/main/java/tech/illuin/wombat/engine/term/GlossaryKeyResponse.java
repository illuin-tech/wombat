package tech.illuin.wombat.engine.term;

import tech.illuin.wombat.core.term.glossary.Choice;
import tech.illuin.wombat.core.term.glossary.Glossary.Chapter;

import java.util.Arrays;
import java.util.List;

/**
 * A metadata key the glossary defines for the terms of a format: what it means whatever the vocabulary giving it.
 *
 * @param format      the format of the terms it describes, e.g. {@code model-id}
 * @param key         the metadata key, e.g. {@code input-price}
 * @param description what its value is
 * @param choices     the values it takes, empty when it isn't one of a known set
 */
public record GlossaryKeyResponse(
    String format,
    String key,
    String description,
    List<ChoiceResponse> choices
) {
    /**
     * @return every key the glossary defines, by format in the Encyclopaedia's order, then in the glossary's
     */
    public static List<GlossaryKeyResponse> all()
    {
        return Arrays.stream(TermFormat.values())
            .flatMap(format -> format.glossary().stream().map(chapter -> of(format, chapter)))
            .toList();
    }

    private static GlossaryKeyResponse of(TermFormat format, Chapter chapter)
    {
        return new GlossaryKeyResponse(format.format(), chapter.key(), chapter.description(), chapter.choices().stream().map(ChoiceResponse::of).toList());
    }

    /**
     * @param key         the value as written, e.g. {@code moe}
     * @param description what it means
     */
    public record ChoiceResponse(String key, String description)
    {
        static ChoiceResponse of(Choice choice)
        {
            return new ChoiceResponse(choice.key(), choice.description());
        }
    }
}
