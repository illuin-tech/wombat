package tech.illuin.wombat.endpoint;

import tech.illuin.wombat.commons.NodeMode;
import tech.illuin.wombat.engine.secret.SecretProperties;

/**
 * @param version its Wombat version ({@code quarkus.application.version}), e.g. to tell the workers running another one;
 *                {@code null} for an anonymous caller when authentication is enabled, as this is public
 * @param mode    the {@code wombat.mode} of the instance, e.g. to show the workers page on an aggregator only;
 *                {@code null} like the version
 * @param secretWriteMode the {@code wombat.secret.write-mode} of the instance, e.g. to show the secrets page when a
 *                        store is writable only; {@code null} like the version
 */
public record AppInfo(
    String version,
    NodeMode mode,
    SecretProperties.WriteMode secretWriteMode,
    Auth auth,
    CurrentUser user,
    Ui ui
)
{
    public record Auth(boolean enabled) {}

    public record Ui(MaxDateRange maxDateRange) {}

    public record MaxDateRange(long millis, String label) {}
}
