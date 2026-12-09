package tech.illuin.wombat.engine.connector.ecologits;

import tech.illuin.wombat.core.asset.term.ModelId;
import tech.illuin.wombat.core.asset.term.ModelProviderId;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.engine.term.persistence.TermRepository;
import tech.illuin.wombat.module.ecologits.EcologitsModule;
import tech.illuin.wombat.module.ecologits.connector.model.EcologitsEstimationResponse;
import tech.illuin.wombat.module.ecologits.referential.EcologitsReferential;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class EcologitsTestData
{

    private EcologitsTestData() {}

    /**
     * Lists the models the test assets name, as Ecologits' referential does: Ecologits estimates only the models it
     * lists, under the provider listing them.
     */
    public static void listModels(TermRepository terms)
    {
        List<TermEntry> models = List.of("mistral-large-latest", "mistral-small-latest").stream()
            .map(key -> new TermEntry(
                ModelId.of(EcologitsModule.VOCABULARY, key),
                null,
                Map.of(EcologitsReferential.PROVIDER_KEY, MetadataValue.term(ModelProviderId.of("ecologits:mistralai")))
            ))
            .toList();
        terms.saveListing(EcologitsModule.VOCABULARY, "ecologits", models, Instant.now(), Duration.ofDays(3));
    }

    public static EcologitsEstimationResponse fakeEstimation()
    {
        return new EcologitsEstimationResponse(new EcologitsEstimationResponse.Impacts(
            metric("energy", "kWh", 0.1, 0.2),
            metric("GWP", "kgCO2eq", 0.001, 0.003),
            metric("ADPe", "kgSbeq", 0.0000001, 0.0000002),
            metric("PE", "MJ", 0.01, 0.02),
            metric("WCF", "L", 0.001, 0.002),
            new EcologitsEstimationResponse.Usage(
                "usage", "Usage",
                metric("energy", "kWh", 0.08, 0.16),
                metric("GWP", "kgCO2eq", 0.0008, 0.0024),
                metric("ADPe", "kgSbeq", 0.00000008, 0.00000016),
                metric("PE", "MJ", 0.008, 0.016),
                metric("WCF", "L", 0.0008, 0.0016)
            ),
            new EcologitsEstimationResponse.Embodied(
                "embodied", "Embodied",
                metric("GWP", "kgCO2eq", 0.0002, 0.0006),
                metric("ADPe", "kgSbeq", 0.00000002, 0.00000004),
                metric("PE", "MJ", 0.002, 0.004)
            )
        ));
    }

    private static EcologitsEstimationResponse.Metric metric(String name, String unit, double min, double max)
    {
        return new EcologitsEstimationResponse.Metric("impact", name, new EcologitsEstimationResponse.Metric.EcologitsRange(min, max), unit);
    }
}
