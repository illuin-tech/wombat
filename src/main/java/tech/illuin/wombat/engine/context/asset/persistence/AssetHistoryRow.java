package tech.illuin.wombat.engine.context.asset.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

import java.time.Instant;

/**
 * A row of one part of what an asset declared over time: its value holds from {@code validFrom} until the next row of
 * the asset.
 */
@MappedSuperclass
public abstract class AssetHistoryRow
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    public Long id;

    @Column(name = "asset_id", nullable = false)
    public String assetId;

    @Column(name = "environment_id", nullable = false)
    public String environmentId;

    @Column(name = "valid_from", nullable = false, columnDefinition = "INTEGER")
    public Instant validFrom;

    /**
     * @return the value as JSON; null for an inferred profile following an edit, when nothing was inferred yet
     */
    public abstract String value();
}
