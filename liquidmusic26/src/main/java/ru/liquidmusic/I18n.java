package ru.liquidmusic;

import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;

/** The two interface languages. The choice lives in the mod settings ("auto" follows the game language). */
final class I18n {
    private static final Map<String, String[]> T = new HashMap<>();

    private static void a(String k, String ru, String en) { T.put(k, new String[]{ru, en}); }

    static {
        a("search", "Поиск...", "Search...");
        a("settings", "Настройки", "Settings");
        a("playlists", "Плейлисты", "Playlists");
        a("favorites", "Избранное", "Favorites");
        a("all_tracks", "Все треки", "All tracks");
        a("view_grid", "Показать сеткой", "Show as a grid");
        a("view_list", "Показать списком", "Show as a list");
        a("prev", "Предыдущий трек", "Previous track");
        a("next", "Следующий трек", "Next track");
        a("play", "Играть", "Play");
        a("pause", "Пауза", "Pause");
        a("fav_add", "Добавить в избранное", "Add to favorites");
        a("fav_remove", "Убрать из избранного", "Remove from favorites");
        a("fav_filter", "Показать только избранное", "Show only favorites");
        a("add_pl", "Добавить в плейлист", "Add to a playlist");
        a("no_tracks", "Здесь пока нет музыки", "No music here yet");
        a("no_tracks_hint", "Положи MP3 файлы в папку:", "Put MP3 files into the folder:");
        a("nothing_found", "Ничего не найдено", "Nothing found");
        a("shuffle", "Перемешивание", "Shuffle");
        a("repeat_off", "Повтор выключен", "Repeat off");
        a("repeat_all", "Повторять всё", "Repeat all");
        a("repeat_one", "Повторять один трек", "Repeat one track");
        a("voice_on", "Музыку слышат в войс чате (нажми, чтобы выключить)", "Music is heard in voice chat (click to turn off)");
        a("voice_off", "Музыку не слышат в войс чате (нажми, чтобы включить)", "Music is not heard in voice chat (click to turn on)");
        a("back", "Назад", "Back");
        a("new_playlist", "Новый плейлист", "New playlist");
        a("playlist_name", "Название плейлиста", "Playlist name");
        a("create", "Создать", "Create");
        a("delete", "Удалить", "Delete");
        a("remove", "Убрать из плейлиста", "Remove from the playlist");
        a("empty", "Пусто", "Empty");
        a("make_pl_first", "Сначала создай плейлист", "Create a playlist first");
        a("tracks", "треков", "tracks");
        a("play_all", "Включить весь плейлист", "Play the whole playlist");
        a("nothing_playing", "Ничего не играет", "Nothing is playing");

        a("s_side", "Откуда вылетает меню", "Menu flies in from");
        a("tip_side", "Сторона экрана, из которой меню выезжает", "The screen side the menu pops out from");
        a("side_right", "Справа", "Right");
        a("side_left", "Слева", "Left");
        a("side_top", "Сверху", "Top");
        a("side_bottom", "Снизу", "Bottom");
        a("s_size", "Размер меню", "Menu size");
        a("tip_size", "Масштаб всего меню", "Scale of the whole menu");
        a("s_opacity", "Прозрачность", "Transparency");
        a("tip_opacity", "Чем больше, тем лучше видно игру сквозь стекло", "Higher is more see-through");
        a("s_theme", "Тема", "Theme");
        a("tip_theme", "Цвета стекла и подсветки", "Colours of the glass and highlights");
        a("theme_glass", "Стекло", "Glass");
        a("theme_neon", "Неон", "Neon");
        a("theme_dark", "Тёмная", "Dark");
        a("theme_pink", "Розовая", "Pink");
        a("s_live", "Переливы фона", "Moving background");
        a("tip_live", "Цветные пятна и блик плавно движутся", "Colour spots and the glint drift slowly");
        a("s_beat", "Фон в такт басу", "Pulse with the bass");
        a("tip_beat", "Пятна на фоне растут под бас", "The spots swell with the bass");
        a("s_corner", "Скругление углов", "Corner radius");
        a("tip_corner", "Насколько круглые углы у меню", "How round the corners are");
        a("s_anim", "Скорость анимации", "Animation speed");
        a("tip_anim", "Скорость вылета и переходов меню", "Speed of the pop-out and transitions");
        a("s_color", "Цвет акцента", "Accent colour");
        a("tip_color", "Цвет ползунков, выбранных кнопок и подсветки", "Colour of sliders, selected buttons and highlights");
        a("s_blur", "Размытие фона", "Background blur");
        a("tip_blur", "Размывать игру за меню (зависит от настройки размытия в игре)", "Blur the game behind the menu (uses the game's blur setting)");
        a("s_lang", "Язык", "Language");
        a("tip_lang", "Язык интерфейса мода", "Language of the mod");
        a("lang_auto", "Авто", "Auto");
        a("s_local", "Я слышу музыку", "I hear the music");
        a("tip_local", "Играть музыку в твоих наушниках", "Play the music to you");
        a("s_game_vol", "Громкость игры", "Game volume");
        a("tip_game_vol", "Общая громкость Minecraft, от неё зависит и музыка у тебя", "Minecraft master volume, your music depends on it");
        a("vc_off", "Войс чат: передача музыки выключена", "Voice chat: music sharing is off");
        a("vc_no_mic", "Войс чат: не подключён, выключен или нет микрофона", "Voice chat: not connected, disabled or no microphone");
        a("vc_ready", "Войс чат: готов, включи трек", "Voice chat: ready, play a track");
        a("vc_sending", "Войс чат: музыка уходит вместе с микрофоном", "Voice chat: music is being sent with your mic");
        a("s_local_vol", "Громкость для меня", "My volume");
        a("tip_local_vol", "Громкость музыки у тебя", "Music volume for you");
        a("s_voice", "Слышат в войс чате", "Heard in voice chat");
        a("tip_voice", "Отправлять музыку в Simple Voice Chat, чтобы её слышали другие", "Send the music into Simple Voice Chat so others hear it");
        a("s_voice_vol", "Громкость в войс чате", "Voice chat volume");
        a("tip_voice_vol", "Громкость музыки, которую слышат другие", "Music volume other players hear");
        a("s_cross", "Плавный переход треков", "Crossfade");
        a("tip_cross", "Сколько секунд старый трек затихает, а новый нарастает", "Seconds the old track fades out while the new one fades in");
        a("sec_graphics", "Графика", "Graphics");
        a("sec_sound", "Звук", "Sound");
        a("sec_card", "Карточка трека", "Now playing card");
        a("sec_keys", "Клавиши", "Hotkeys");
        a("sec_other", "Прочее", "Other");
        a("s_duck", "Тише, когда говорят", "Quieter when someone talks");
        a("tip_duck", "Музыка сама становится тише, когда кто-то говорит в войс чате", "The music gets quieter while someone talks in voice chat");
        a("s_hud", "Показывать карточку", "Show the card");
        a("tip_hud", "Карточка трека и эквалайзер поверх игры", "Track card and equalizer on top of the game");
        a("s_card_sec", "Большая карточка", "Full card");
        a("tip_card_sec", "Сколько секунд висит до того, как сомнётся", "Seconds before it crumples");
        a("s_square_sec", "Квадратик", "Small square");
        a("tip_square_sec", "Сколько секунд висит квадратик (до конца вправо - весь трек)", "How long the square stays (far right = whole track)");
        a("whole_track", "весь трек", "whole track");
        a("not_set", "не назначено", "not set");
        a("tip_hotkey", "Нажми, чтобы выбрать песню", "Click to choose a track");
        a("pick_for", "Песня для", "Track for");
        a("add_mp3", "Добавить MP3", "Add MP3");
        a("tip_add_mp3", "Открыть папку, куда нужно положить музыку", "Open the folder where the music goes");
        a("refresh", "Обновить список", "Refresh list");
        a("tip_refresh", "Заново прочитать папку с музыкой", "Scan the music folder again");
        a("folder_is", "Папка с музыкой:", "Music folder:");
        a("sec", "с", "s");
        a("added", "Добавлено песен:", "Songs added:");
        a("cover_set", "Новая обложка:", "New cover:");
        a("drop_bad", "Можно перетащить MP3, а картинку PNG или JPG на трек", "Drop an MP3, or a PNG/JPG picture onto a track");
        a("show_guide", "Показать обучение", "Show the tour");
        a("tip_guide", "Ещё раз пройти по кнопкам меню", "Walk through the buttons again");
        a("skip", "Пропустить", "Skip");
        a("further", "Далее", "Next");
        a("done", "Готово", "Done");
        a("guide0", "Привет! Это Liquid Music. Коротко покажем, что где находится.", "Hi! This is Liquid Music. A quick look at what is where.");
        a("guide1", "Настройки, плейлисты и кнопка, которая оставляет в списке только избранное.", "Settings, playlists and the button that shows only favorites.");
        a("guide2", "Предыдущий трек, пауза, следующий и переключение между списком и сеткой.", "Previous, pause, next, and the switch between list and grid.");
        a("guide3", "Поиск по названию: нажми и пиши.", "Search by name: click and type.");
        a("guide4", "Нажми на песню, чтобы включить. Сердечко добавляет в избранное, плюс кладёт в плейлист.", "Click a song to play it. The heart marks a favorite, the plus adds it to a playlist.");
        a("guide5", "Перемешивание, повтор и микрофон: будет ли музыка слышна в войс чате.", "Shuffle, repeat, and the mic: whether voice chat hears the music.");
        a("guide6", "Полоса трека: нажми или потяни, чтобы перемотать.", "The track bar: click or drag to seek.");
        a("guide7", "Перетащи MP3 мышкой в это окно, и он добавится. Картинку на песню - будет обложка. MP3 на плейлист - попадёт в него.", "Drag an MP3 onto this window to add it. A picture onto a song becomes its cover. An MP3 onto a playlist joins it.");
        a("guide8", "Клавиши для меню и быстрого выбора назначаются в настройках управления Minecraft. Это обучение можно открыть снова в настройках мода.", "Keys for the menu and quick pick are set in Minecraft controls. The mod settings can show this tour again.");
    }

    static boolean ru() {
        String l = Config.get().lang;
        if ("ru".equals(l)) return true;
        if ("en".equals(l)) return false;
        try {
            String code = Minecraft.getInstance().options.languageCode;
            return code != null && code.toLowerCase().startsWith("ru");
        } catch (Throwable t) {
            return false;
        }
    }

    static String t(String key) {
        String[] v = T.get(key);
        if (v == null) return key;
        return ru() ? v[0] : v[1];
    }
}
