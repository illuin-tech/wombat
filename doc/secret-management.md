# Secret Management

Wombat assets sometimes include sources or activity resolvers that need to interact with other systems.
In such cases, said systems will probably require authentication of some kind, which means the wombat assets needs to be able to reference such credentials in a secure fashion.

For this purpose, Wombat uses a `SecretResolver` abstraction for providing credentials at instantiation time.

## Secret Resolver Chain

The `SecretResolver` tries several providers one after the other, and the first one to have a value for the key wins:

```mermaid
graph LR
    REQUEST[Request]

    subgraph WRITEABLE[Write-able SecretResolver]
        direction LR
        DATABASE[Database - optional]
        VAULT[Vault - optional]
    end

    subgraph READ_ONLY[Read-only SecretResolver]
        direction LR

        VAULT_READ[Vault - optional]
        KEYSTORE[Keystore - optional]
        DIRECTORY[Directory - optional]
        ENVIRONMENT[Environment]

        VAULT_READ --> KEYSTORE
        KEYSTORE --> DIRECTORY
        DIRECTORY --> ENVIRONMENT
    end

    REQUEST -.-> DATABASE
    REQUEST -.-> VAULT
    REQUEST -.-> VAULT_READ
    DATABASE -.-> VAULT_READ
    VAULT -.-> KEYSTORE
```

In order, these are:
1. the **writable** resolver, if you enabled one with `wombat.secret.write-mode`: either the [database](#database-backed-secretresolver) or [Vault](#vault-backed-secretresolver)
2. **Vault** in read-only mode, if it is enabled and isn't already the writable resolver
3. the [**keystore**](#keystore-backed-secretresolver), if it is configured
4. the [**directory**](#directory-backed-secretresolver), if it is configured
5. the [**environment**](#environment-backed-secretresolver), always

The default write mode is `disabled`, in which case there is no writable resolver. Changing it requires a restart.

> 🚨 The next provider is only tried when a key is missing, not when a provider fails.
> Database and Vault errors (unavailable service, denied access, malformed entry, secret-integrity error, etc.) are propagated, they never silently fall back to another source.

### Caching

The whole chain sits behind an in-memory cache, so that a secret needed on every poll doesn't query the database or Vault each time.
A value is kept for `wombat.secret.cache.ttl` after it was read:

```yaml
wombat:
  secret:
    cache:
      ttl: 10m  # optional (default: 10m) - 0 disables the cache
```

How long you'll wait for a change to be seen depends on how it was made:
* a write or a delete through `/api/secrets` applies at once on the instance that served it, and within the TTL on other replicas
* a change made outside Wombat (Vault tooling, a rotated file in the directory or keystore) is seen within the TTL
* a newly provisioned secret is seen at once, since missing keys are not cached (and neither are errors, such as an unreachable Vault)

Cached values stay in memory in plaintext, for up to the TTL. Set it to `0` if you'd rather only keep them for as long as a client needs them.

## Secret administration

With a writable resolver, admins can manage its secrets from the **Secrets** page (`/secrets`, in the **Settings** menu), or through the API:

| Method and path               | Operation                                                                                         |
|-------------------------------|---------------------------------------------------------------------------------------------------|
| `GET /api/secrets`            | Lists the keys, with their creation and update timestamps. Values are not returned                |
| `POST /api/secrets`           | Creates a value with `{"key":"...","value":"..."}`. A key that already exists returns a `409`, and keeps its value. Keys must match `^[A-Za-z0-9_-]+$`, as asset forms only accept those |
| `PUT /api/secrets`            | Creates or replaces a value with `{"key":"...","value":"..."}`. Keys and values must not be blank |
| `DELETE /api/secrets?key=...` | Deletes a key. A blank key is rejected, and a key that is not found returns a `404`               |

This only affects the writable resolver: read-only sources (the environment, directory, keystore, or Vault in read-only mode) can't be managed that way.

The page removes the line breaks at the end of a value, as a token pasted with one would make an invalid HTTP header. The API stores values as they are.

The page and these endpoints are there in `database` and `vault` modes, whether or not authentication is on, and you will find the endpoints in the OpenAPI document. They are left out when writes are disabled.

> 🚨 Without authentication, anyone who can reach Wombat can manage its secrets, so keep it enabled on reachable deployments.
> Also use TLS for clients, and protect the connection between Wombat and a TLS-terminating proxy if you have one.

No endpoint ever returns a value in plaintext, but you still have to be careful when sending one: use a trusted client, and don't leave it in shell history, process arguments, proxy request-body logs or other telemetry.

These endpoints are turned on or off at startup, which Quarkus doesn't support in native builds (`@EndpointDisabled`). Use the JVM distribution if you need to choose a write mode.

### Checking a key

`GET /api/secret-keys/check?key=...` tells whether a key can be resolved, by any of the configured resolvers:

```json
{"key": "...", "exists": true}
```

This is what the asset forms use to flag unknown keys. It never returns the value, and it's available whatever the write mode.

It requires `api.secret.read`, and keys must match `^[A-Za-z0-9_-]+$` (you'll get a `400` otherwise).

## Environment-backed `SecretResolver`

This one is always enabled, there is nothing to configure.

It only reads variables prefixed with `WOMBAT_ASSET_SECRET_`: for instance, the key `PROM_PASSWORD` reads `WOMBAT_ASSET_SECRET_PROM_PASSWORD`.
Since assets name the keys they want, the prefix keeps them from reading the other variables of the process (like the database credentials).

## Directory-backed `SecretResolver`

This one reads secrets from a directory containing one file per secret, named after its key:

```yaml
wombat:
  secret:
    directory:
      path: "/run/secrets" # optional (default: not configured; resolver disabled) - directory containing one file per secret.
```

Files are read as UTF-8 text. If a file is missing or blank, the next resolver is tried.

## Keystore-backed `SecretResolver`

This one reads secrets from a Java keystore:

```yaml
wombat:
  secret:
    keystore:
      path: "/run/secrets/keystore.p12" # optional (default: not configured; resolver disabled) - keystore file.
      password: "${WOMBAT_SECRET_KEYSTORE_PASSWORD}" # optional (default: no password) - keystore and default key password.
      type: "PKCS12" # optional (default: PKCS12) - Java keystore type.
```

The password is used both for loading the keystore and as the default key password. Provide it through external configuration, rather than committing it.

If an alias or its value is missing, the next resolver is tried.

Note that what can be read depends on the keystore type and provider: not every type supports secret-key entries.

## Database-backed `SecretResolver`

The `database` resolver is a read/write resolver that can be enabled with the `wombat.secret.write-mode: database` option (default value is `disabled`).

> ⚠️ We want to stress that the `database` mode is intended for "simple" setups where no other secret management is available. For a typical production setup we highly recommend using a dedicated key-store like hashicorp/vault: it will be simpler to manage in the long run and you can trust their robustness with regards to security. That being said, if this is not something you can count on, the `database` module is designed to be resilient enough for production use.

> ⚠️ If you do use a third-party key-store but it does not have a Wombat integration, don't hesitate to reach out to us so we can figure out a way to add support for it.

Secrets are stored using envelope encryption: each value is encrypted with its own data key, which is itself encrypted ("wrapped") with a key-encryption key (KEK) that you provide.
* the database only contains ciphertext and wrapped data keys, never plaintext values nor KEKs
* each write uses a fresh AES-256-GCM data key and independent nonces
* deleting a key removes its row, but its ciphertext can remain in database backups until they expire (without the KEKs needed to decrypt it)

### Configuration

You need at least one KEK, and to tell which one is active:

```yaml
wombat:
  secret:
    write-mode: database # optional (default: disabled) - set to `database` to enable database-backed writes and resolution.
    database:
      active-kek-id: "new" # required in `database` mode - must match one of the configured KEK IDs.
      kek:
        new: "${WOMBAT_SECRET_KEK_NEW}" # required active key - Base64 for 32 bytes, provided externally.
        old: "${WOMBAT_SECRET_KEK_OLD}" # required only while stored rows or retained backups depend on this key.
```

Each KEK is 32 random bytes in Base64, for instance:

```sh
openssl rand -base64 32
```

Get them from your organization's secret-management service, or generate them on a trusted machine and import them directly into that service. From there:
* inject them at runtime, through your secret manager or the environment
* keep each key under the same id on all instances
* hold on to them for as long as live data or backups depend on them

A new store only needs the active key. Previous ones have to stay configured as long as rows or retained backups depend on them.

> 🚨 Never commit a KEK, nor put it in the database, its backups, application logs or request bodies.

Note that Wombat needs the actual key, not a KMS key id or alias, so a non-exportable KMS key can't be used directly.

### Secrets needed at startup

Wombat checks that the secrets required by its configured assets exist when it starts:
* in `disabled` mode, this is done early on
* in `database` mode, this is done after the database is restored and migrated, but before environments are reconciled

This means an empty database can't provide the credentials for the assets of its own instance. To get around this, you can either:
* provide them through a lower-priority source first
* start without the assets requiring them, populate the database, then enable these assets

Resolving secrets from the database also works when authentication is disabled.

### KEK rotation and backups

**1. Generate a new KEK**, then distribute both the old and new ones to **every** instance, under consistent ids, before changing the active id.

**2. Roll out the new active id** to every instance, while keeping the old KEKs.
Wait for the rollout to finish before going further, otherwise an old instance could keep writing with the previous key.

**3. Rewrap the existing rows** by calling `POST /api/secrets/database/rewrap` until `remaining` is zero.

Each call goes through at most ten batches of 100 rows, in separate transactions, so you can safely retry after a failure or an interruption.
The response gives you the number of rows scanned, rewrapped, failed, in conflict, and remaining:
* look into failures and conflicts: rows with a missing KEK or a corrupted wrapped key are left as they are
* failing rows are tried again on each call and count towards its limit, so fix them if you want the next ones to go through

**4. Retire the old KEKs**, once no instance, live row or retained backup needs them.
Restoring an older backup requires its KEKs even after everything has been rewrapped, so keep them somewhere safe (outside the database and its backups) until those backups have expired.

Rewrapping only changes the wrapped data key, its nonce, the KEK id and the concurrency revision. The secret itself is neither decrypted nor rewritten.

## Vault-backed `SecretResolver`

Wombat supports HashiCorp Vault KV v2, once you set `wombat.secret.vault.enabled` to `true` (default is `false`). It has two modes:
* **read-only**, by default: Vault only resolves keys that are provisioned with Vault tooling, and the management API doesn't see it. It works along with any other write mode, e.g. next to the `database` writer (which takes precedence for keys present in both)
* **read-write**, if you also set `wombat.secret.write-mode: vault`: Vault is then the writer behind the management API, and the first resolver to be tried

The startup logs will tell you which mode is in use.

Note that if you set the write mode to `vault` without `enabled`, Vault is not used at all and there is no writer, so calls to the management API fail.

### Configuration

The Vault URL, KV v2 mount and authentication are configured through the [Quarkiverse Vault extension](https://docs.quarkiverse.io/quarkus-vault/dev/index.html), in both modes:

```yaml
wombat:
  secret:
    write-mode: vault # read-write mode. Leave it out for read-only mode.
    vault:
      enabled: true # required to use Vault (default: false) - read-only unless `write-mode: vault`.
      path-prefix: wombat

# This configuration is for demonstration purposes only;
# Use the original Quarkiverse-Vault documentation as a reference.
quarkus:
  vault:
    url: "${VAULT_ADDR}"
    kv-secret-engine-mount-path: secret
    tls:
      ca-cert: "/etc/vault/ca.pem"
      skip-verify: false
    authentication:
      app-role:
        role-id: "${VAULT_ROLE_ID}"
        secret-id: "${VAULT_SECRET_ID}"
```

### Paths and manual provisioning

Each key maps to one KV v2 entry at `<mount>/<prefix>/<key>`, with a single string field named `value`.

For instance, here is how to provision `team/service` outside Wombat, from a protected file containing the value:

```bash
vault kv put -mount=secret wombat/team/service value=@/run/secrets/service-token
```

Keep the prefix for Wombat only:
* when it writes a key, it replaces all of the entry's data
* an entry whose `value` is missing, blank or not a string is an error, the next resolver isn't tried

The prefix, mount path and key have to be relative paths, i.e. non-empty segments separated by a single `/`:
* segments can contain ASCII letters, digits, `.`, `_`, `~` and `-`
* anything else is rejected: `.` and `..` segments, leading, trailing or repeated slashes, control characters, backslashes and URI metacharacters

The management API returns a client error for invalid keys.

Also, key names are visible in Vault paths and metadata, so don't put anything secret in there.

### Missing keys and failures

In both modes, the next resolver is tried if the key is missing, or if its current version was soft-deleted.
Failures are propagated, whether they come from authentication, permissions, an invalid route, a malformed response or the network.

> 💡 Some Vault `404` responses (like an empty error list) don't tell a missing key from a wrong mount or route. They are treated as missing keys, so check your mount separately.

The secrets required at startup are checked when the write mode says so: early on with `disabled`, after persistence is set up (and before environments are reconciled) with `database` or `vault`.

### Read-only mode

Set `wombat.secret.vault.enabled: true` and keep another write mode (`disabled` or `database`).
Wombat reads the keys under the prefix, and never writes, deletes or lists them.

It only needs to read data and metadata, e.g. for a `secret` mount and the `wombat` prefix:

```hcl
path "secret/data/wombat/*" {
  capabilities = ["read"]
}
path "secret/metadata/wombat/*" {
  capabilities = ["read"]
}
```

Metadata is read first, so that a soft-deleted current version counts as missing instead of resolving an older one.

### Read-write mode

Set both `wombat.secret.vault.enabled: true` and `wombat.secret.write-mode: vault`.

If you were using the database before, its secrets are not migrated automatically.

### Scoped Vault policy

In read-write mode, Wombat needs to read, create and update data, delete specific versions, and read and list metadata.

For a `secret` mount and the `wombat` prefix, the policy looks like this:

```hcl
path "secret/data/wombat/*" {
  capabilities = ["create", "update", "read"]
}
path "secret/delete/wombat/*" {
  capabilities = ["update"]
}
path "secret/metadata/wombat" {
  capabilities = ["list"]
}
path "secret/metadata/wombat/*" {
  capabilities = ["list", "read"]
}
```

When listing secrets, the API only returns active current versions, sorted by key, with the creation times of the key and of its current version.
This reads the metadata of each entry (never its value), so expect many Vault requests if you have a lot of them.
If the metadata-list permission is missing, or if Vault fails in any other way, you get an error rather than an empty list.

### Deletion and retention

Deleting through Wombat is a soft-delete of the latest version it has seen, other versions and the metadata are left as they are.

From there, the key is missing as far as Wombat is concerned, even if older versions remain.
These versions still follow Vault's retention and recovery policies, and you may recover them with Vault tooling: Wombat has no endpoint for managing versions, nor automatic rotation.

Reading the metadata and deleting the version are two separate calls, so concurrent writes or deletes can affect the reported result.
A newer version written in between is never deleted, though.
