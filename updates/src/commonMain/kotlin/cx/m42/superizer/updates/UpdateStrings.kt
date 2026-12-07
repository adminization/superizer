package cx.m42.superizer.updates

/**
 * Every word of the self-update, one table per language — the same discipline as `HostStrings`
 * (an interface, so a language missing an entry does not build; counts and values are parameters).
 *
 * The module keeps its own tables rather than adding to `HostStrings`: `ui` must not grow a
 * dependency on a module most hosts never take, and these words are read only where it is taken.
 * Spanish is here although `HostStrings` has no Spanish table yet: the first host to take this
 * module speaks it.
 */
public interface UpdateStrings {
    public val langTag: String

    public val title: String
    public val checking: String
    public val neverChecked: String
    /** [age] is already a phrase: `5 min`, `2 h`. */
    public fun lastChecked(age: String): String
    public fun available(build: Int): String
    public fun installed(build: Int): String
    public val check: String
    public fun install(build: Int): String
    public val releases: String
    public val hint: String
    public fun promptTitle(build: Int): String
    public fun promptText(installed: Int): String
    public val later: String
    public val update: String
    public fun downloading(percent: Int): String
    public val installing: String
    public val cancel: String
    public fun age(minutes: Long): String
    public fun updated(build: Int): String
    public val updatedHint: String
    public val channel: String

    public fun message(message: UpdateMessage): String
}

internal object UpdateStringsEn : UpdateStrings {
    override val langTag = "en"
    override val title = "Updates"
    override val checking = "Checking…"
    override val neverChecked = "Not checked yet"
    override fun lastChecked(age: String) = "Checked $age ago"
    override fun available(build: Int) = "Build $build is available"
    override fun installed(build: Int) = "build $build"
    override val check = "Check for updates"
    override fun install(build: Int) = "Update to build $build"
    override val releases = "Releases"
    override val hint = "This build was not installed from a store: every 6 hours it checks the GitHub releases itself and offers to update."
    override fun promptTitle(build: Int) = "Build $build is out"
    override fun promptText(installed: Int) = "Build $installed is installed now. Update?"
    override val later = "Later"
    override val update = "Update"
    override fun downloading(percent: Int) = "Downloading the update… $percent %"
    override val installing = "Installing… Android may ask you to confirm; the app closes once it is installed."
    override val cancel = "Cancel"
    override fun age(minutes: Long) = when {
        minutes >= 1440 -> "${minutes / 1440} d"
        minutes >= 60 -> "${minutes / 60} h"
        else -> "$minutes min"
    }
    override fun updated(build: Int) = "Updated to build $build"
    override val updatedHint = "Tap to open."
    override val channel = "App updates"
    override fun message(message: UpdateMessage) = when (message) {
        UpdateMessage.UpToDate -> "This is the latest build."
        is UpdateMessage.CheckFailed -> "Could not check for updates: ${message.reason}"
        is UpdateMessage.Failed -> "The update was not installed: ${message.reason}"
        UpdateMessage.AllowInstall -> "Allow this app to install apps and come back — the update will continue."
        UpdateMessage.AllowInstallManual -> "Open Settings → Apps → this app → “Install unknown apps” and allow it."
        UpdateMessage.OtherKey -> "This build is signed with a different key, so Android will not install it over the one you have — that happens when the app came from a store. Uninstall it and install the APK from the release once by hand; updates then arrive by themselves."
        UpdateMessage.Cancelled -> "Installation cancelled."
    }
}

internal object UpdateStringsRu : UpdateStrings {
    override val langTag = "ru"
    override val title = "Обновления"
    override val checking = "Проверяю…"
    override val neverChecked = "Ещё не проверялось"
    override fun lastChecked(age: String) = "Проверено $age назад"
    override fun available(build: Int) = "Доступна сборка $build"
    override fun installed(build: Int) = "сборка $build"
    override val check = "Проверить обновления"
    override fun install(build: Int) = "Обновить до сборки $build"
    override val releases = "Релизы"
    override val hint = "Эта сборка поставлена не из магазина: раз в 6 часов она сама проверяет релизы на GitHub и предлагает обновиться."
    override fun promptTitle(build: Int) = "Вышла сборка $build"
    override fun promptText(installed: Int) = "Сейчас установлена сборка $installed. Обновить?"
    override val later = "Позже"
    override val update = "Обновить"
    override fun downloading(percent: Int) = "Скачиваю обновление… $percent %"
    override val installing = "Устанавливаю… Android может попросить подтвердить, после установки приложение закроется."
    override val cancel = "Отмена"
    override fun age(minutes: Long) = when {
        minutes >= 1440 -> "${minutes / 1440} дн"
        minutes >= 60 -> "${minutes / 60} ч"
        else -> "$minutes мин"
    }
    override fun updated(build: Int) = "Обновлено до сборки $build"
    override val updatedHint = "Нажмите, чтобы открыть."
    override val channel = "Обновления приложения"
    override fun message(message: UpdateMessage) = when (message) {
        UpdateMessage.UpToDate -> "Установлена последняя сборка."
        is UpdateMessage.CheckFailed -> "Не удалось проверить обновления: ${message.reason}"
        is UpdateMessage.Failed -> "Обновление не установлено: ${message.reason}"
        UpdateMessage.AllowInstall -> "Разрешите приложению устанавливать приложения и вернитесь — обновление продолжится."
        UpdateMessage.AllowInstallManual -> "Откройте Настройки → Приложения → это приложение → «Установка неизвестных приложений» и разрешите."
        UpdateMessage.OtherKey -> "Эта сборка подписана другим ключом, и Android не поставит её поверх установленной — так бывает, если приложение стоит из магазина. Удалите его и один раз поставьте APK из релиза вручную, дальше обновления пойдут сами."
        UpdateMessage.Cancelled -> "Установка отменена."
    }
}

internal object UpdateStringsEs : UpdateStrings {
    override val langTag = "es"
    override val title = "Actualizaciones"
    override val checking = "Comprobando…"
    override val neverChecked = "Aún no comprobado"
    override fun lastChecked(age: String) = "Comprobado hace $age"
    override fun available(build: Int) = "Disponible la versión $build"
    override fun installed(build: Int) = "versión $build"
    override val check = "Buscar actualizaciones"
    override fun install(build: Int) = "Actualizar a la versión $build"
    override val releases = "Versiones"
    override val hint = "Esta versión no se instaló desde una tienda: cada 6 horas consulta las versiones de GitHub y ofrece actualizar."
    override fun promptTitle(build: Int) = "Ya está la versión $build"
    override fun promptText(installed: Int) = "Ahora está instalada la versión $installed. ¿Actualizar?"
    override val later = "Más tarde"
    override val update = "Actualizar"
    override fun downloading(percent: Int) = "Descargando la actualización… $percent %"
    override val installing = "Instalando… Android puede pedir confirmación; la app se cerrará al terminar."
    override val cancel = "Cancelar"
    override fun age(minutes: Long) = when {
        minutes >= 1440 -> "${minutes / 1440} d"
        minutes >= 60 -> "${minutes / 60} h"
        else -> "$minutes min"
    }
    override fun updated(build: Int) = "Actualizado a la versión $build"
    override val updatedHint = "Toca para abrir."
    override val channel = "Actualizaciones de la app"
    override fun message(message: UpdateMessage) = when (message) {
        UpdateMessage.UpToDate -> "Es la última versión."
        is UpdateMessage.CheckFailed -> "No se pudo buscar actualizaciones: ${message.reason}"
        is UpdateMessage.Failed -> "La actualización no se instaló: ${message.reason}"
        UpdateMessage.AllowInstall -> "Permite que esta app instale aplicaciones y vuelve: la actualización continuará."
        UpdateMessage.AllowInstallManual -> "Abre Ajustes → Aplicaciones → esta app → «Instalar aplicaciones desconocidas» y permítelo."
        UpdateMessage.OtherKey -> "Esta versión está firmada con otra clave y Android no la instalará sobre la actual; pasa cuando la app viene de una tienda. Desinstálala e instala el APK de la versión a mano una vez; después las actualizaciones llegarán solas."
        UpdateMessage.Cancelled -> "Instalación cancelada."
    }
}

public val UpdateStringTables: Map<String, UpdateStrings> = listOf(UpdateStringsEn, UpdateStringsRu, UpdateStringsEs).associateBy { it.langTag }

/** By primary subtag, English when the language has no table — the rule `hostStringsFor` uses. */
public fun updateStringsFor(langTag: String): UpdateStrings =
    UpdateStringTables[langTag.substringBefore('-').substringBefore('_').lowercase()] ?: UpdateStringsEn
