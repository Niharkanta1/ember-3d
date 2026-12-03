package dev.ember3d.i18n;

import dev.ember3d.core.PublicApi;

/** The language of context.strings() changed (F-025). */
@PublicApi
public record LanguageChanged(String language) {
}
