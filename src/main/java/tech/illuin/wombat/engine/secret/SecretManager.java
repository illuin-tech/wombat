package tech.illuin.wombat.engine.secret;

import tech.illuin.wombat.core.secret.SecretWriter;

/** What the management API does with the writable store: a {@link SecretWriter} that can also create without overwriting. */
public interface SecretManager extends SecretWriter
{
    /** @throws SecretConflictException when the store already holds {@code key}, whose value is left as it is */
    void createSecret(String key, String value);
}
