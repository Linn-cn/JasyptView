package com.jasyptview.settings;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Application-scoped preferences shared by every project.
 */
@Service(Service.Level.APP)
@State(name = "JasyptViewGlobalSettings", storages = @Storage("jasyptview-global.xml"))
public final class JasyptGlobalSettings
        implements PersistentStateComponent<JasyptGlobalSettings.State> {

    private State state = new State();

    public static @NotNull JasyptGlobalSettings getInstance() {
        return ApplicationManager.getApplication().getService(JasyptGlobalSettings.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
    }

    public @NotNull JasyptLanguage getLanguage() {
        return JasyptLanguage.fromId(state.language);
    }

    public void setLanguage(@NotNull JasyptLanguage language) {
        state.language = language.id();
    }

    public static final class State {
        public String language = JasyptLanguage.FOLLOW_IDE.id();
    }
}
