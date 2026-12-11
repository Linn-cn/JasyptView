package com.jasyptview.key;

import com.jasyptview.JasyptBundle;
import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.credentialStore.Credentials;
import com.intellij.ide.passwordSafe.PasswordSafe;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Stores one Jasypt password per project in the IDE Password Safe. The project path is never
 * written into the project itself.
 */
public final class ProjectKeyStore {
    private static final String SERVICE_NAME = "com.jasyptview.project";
    private static final String USERNAME = "jasypt";

    private final Project project;

    public ProjectKeyStore(@NotNull Project project) {
        this.project = project;
    }

    public @Nullable String read() {
        try {
            Credentials credentials = PasswordSafe.getInstance().get(attributes());
            return credentials == null ? null : credentials.getPasswordAsString();
        } catch (Throwable ignore) {
            return null;
        }
    }

    public void save(@NotNull String password) {
        try {
            PasswordSafe.getInstance().set(attributes(), new Credentials(USERNAME, password));
        } catch (Throwable error) {
            throw new IllegalStateException(
                    JasyptBundle.message("key.passwordSafeWriteFailed", error.getMessage()), error);
        }
    }

    public void clear() {
        try {
            PasswordSafe.getInstance().set(attributes(), null);
        } catch (Throwable ignore) {
            // Nothing to clear or Password Safe is unavailable.
        }
    }

    private CredentialAttributes attributes() {
        String projectKey = project.getLocationHash();
        if (projectKey == null || projectKey.isBlank()) {
            projectKey = Integer.toHexString(project.getBasePath() == null ? project.getName().hashCode() : project.getBasePath().hashCode());
        }
        return new CredentialAttributes(SERVICE_NAME + ":" + projectKey);
    }
}
