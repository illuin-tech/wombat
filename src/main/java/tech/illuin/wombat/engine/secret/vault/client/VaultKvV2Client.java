package tech.illuin.wombat.engine.secret.vault.client;

import io.quarkus.vault.client.api.secrets.kv2.VaultSecretsKV2ReadSecretData;
import io.quarkus.vault.client.api.secrets.kv2.VaultSecretsKV2ReadSecretMetadataResultData;

import java.util.List;
import java.util.Optional;

public interface VaultKvV2Client
{
    List<String> listSecrets(String path);

    Optional<VaultSecretsKV2ReadSecretMetadataResultData> readSecretMetadata(String path);

    VaultSecretsKV2ReadSecretData readSecret(String path, int version);

    void writeSecret(String path, String value);

    /**
     * Writes only while the current version is still {@code expectedVersion}, zero for a path without any.
     *
     * @return whether it was written
     */
    boolean writeSecretIfVersion(String path, String value, int expectedVersion);

    void deleteSecretVersion(String path, int version);
}
