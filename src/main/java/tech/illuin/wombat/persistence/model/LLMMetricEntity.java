package tech.illuin.wombat.persistence.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import tech.illuin.wombat.core.activity.llm.TokenUsage;
import tech.illuin.wombat.core.source.data.LLMData;

import static tech.illuin.wombat.core.activity.llm.TokenKind.CACHED_INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.INPUT;
import static tech.illuin.wombat.core.activity.llm.TokenKind.OUTPUT;

@Entity
@Table(name = "model_metrics")
public class LLMMetricEntity extends MetricEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    public Long id;

    @Column(name = "instant_ms", nullable = false, columnDefinition = "INTEGER")
    public long instantMs;

    @Convert(converter = LLMDataConverter.class)
    @Column(nullable = false)
    public LLMData data;

    /* Each token column is null when the row's source does not measure that kind */
    @Column(name = "output_tokens", columnDefinition = "INTEGER")
    public Long outputTokens;

    @Column(name = "input_tokens", columnDefinition = "INTEGER")
    public Long inputTokens;

    @Column(name = "cached_input_tokens", columnDefinition = "INTEGER")
    public Long cachedInputTokens;

    @Column(name = "request_count", nullable = false, columnDefinition = "INTEGER")
    public long requestCount;

    @Convert(converter = BooleanFlagConverter.class)
    @Column(name = "compacted", nullable = false, columnDefinition = "INTEGER")
    public boolean compacted;

    /**
     * Fills the token columns from {@code tokens}, leaving null the kinds it does not measure.
     */
    public void assignTokens(TokenUsage tokens)
    {
        this.inputTokens = tokens.by(INPUT).orElse(null);
        this.cachedInputTokens = tokens.by(CACHED_INPUT).orElse(null);
        this.outputTokens = tokens.by(OUTPUT).orElse(null);
    }
}
