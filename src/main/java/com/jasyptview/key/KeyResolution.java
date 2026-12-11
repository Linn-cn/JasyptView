package com.jasyptview.key;

import com.jasyptview.core.CryptoOverrides;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record KeyResolution(
        boolean available,
        @Nullable String password,
        @NotNull String source,
        @NotNull String detail,
        @NotNull CryptoOverrides overrides
) {
    public KeyResolution {
        overrides = overrides == null ? CryptoOverrides.empty() : overrides;
    }

    public static @NotNull KeyResolution available(
            @NotNull String password,
            @NotNull String source,
            @NotNull String detail,
            @Nullable CryptoOverrides overrides
    ) {
        return new KeyResolution(true, password, source, detail, overrides == null ? CryptoOverrides.empty() : overrides);
    }

    public static @NotNull KeyResolution unavailable(@NotNull String detail) {
        return new KeyResolution(false, null, "", detail, CryptoOverrides.empty());
    }

    /**
     * Never let a password leak through debug logging.
     */
    @Override
    public String toString() {
        return "KeyResolution[available=" + available
                + ", source=" + source
                + ", detail=" + detail
                + ", password=" + (password == null ? "<none>" : "<hidden>")
                + ']';
    }
}
