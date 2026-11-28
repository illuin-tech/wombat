package tech.illuin.wombat.endpoint;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import tech.illuin.wombat.core.activity.commons.ActivityData;
import tech.illuin.wombat.core.evaluation.EvaluationReport;
import tech.illuin.wombat.core.evaluation.impact.commons.AssetImpact;

/**
 * An asset's impact, served with its fields as they are, and the activity it was evaluated from, so that the dashboard
 * shows what the core computed rather than inverting the impact's figures.
 *
 * @param activity the activity of the range the impact covers, null when the report holds none for it
 */
public record AssetImpactResponse(
    @JsonUnwrapped AssetImpact impact,
    ActivityData activity
)
{
    public static AssetImpactResponse from(AssetImpact impact, EvaluationReport report)
    {
        ActivityData activity = report.activity(impact.assetIdentity())
            .flatMap(asset -> asset.activity().stream()
                .filter(slot -> slot.range().equals(impact.range()))
                .findFirst()
            )
            .orElse(null);
        return new AssetImpactResponse(impact, activity);
    }
}
