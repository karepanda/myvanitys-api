# Development Environment Setup

## Run the Application from IntelliJ IDEA

### Maven Run Configuration

1. Go to **Run > Edit Configurations...**
2. Click the **+** button and select **Maven**
3. Configure the following values:
    - **Name**: `MyVanitys Run`
    - **Command line**: `spring-boot:run`
    - **Properties**: `spring-boot.run.profiles=local`

   ![Configuration Example](https://i.ibb.co/... "Upload a screenshot if possible")

4. Click **Apply** and then **OK**
5. Now you can run the application by selecting this configuration and clicking the run button

### Alternative Configuration as Java Application

If the Maven configuration does not work properly, you can use this alternative:

1. Go to **Run > Edit Configurations...**
2. Click the **+** button and select **Application**
3. Configure the following values:
    - **Name**: `MyVanitys Application`
    - **Main class**: `com.myvanitys.api.YourMainClass` (adjust according to your main class)
    - **VM options**: `-Dspring.profiles.active=local`
4. Click **Apply** and then **OK**

## Required environment variables

### JWT signing key

Select the Spring profile explicitly and inject `JWT_SECRET` into the IDE run configuration
or application container. No profile or signing secret is selected by default.
Generate a fresh random secret as described in [README.md](README.md#jwt-signing-key).
Use at least 32 UTF-8 bytes. Missing, blank, unresolved, short, and known development
keys stop startup. Do not store secrets in shared IDE configuration or source control.

### OAuth transaction encryption key

The OAuth transaction flow encrypts the PKCE code verifier at rest with AES-256-GCM. Provide a
base64-encoded 32-byte key through the `OAUTH_TRANSACTION_ENCRYPTION_KEY` environment variable
(mapped to `auth.oauth.transaction.encryption-key`).

There is intentionally **no default key in the repository**. The application fails fast at startup
if the key is missing, is not valid base64, or does not decode to exactly 32 bytes.

Generate one and export it before running the application:

```bash
openssl rand -base64 32
```

```bash
export OAUTH_TRANSACTION_ENCRYPTION_KEY="<value printed above>"
```

The `test` profile ships its own throwaway key in `src/test/resources/application-test.yml`; never
reuse that value outside tests.

