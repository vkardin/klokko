<!-- header:start -->
<p align="center"><img src=".github/assets/banner-ru.png" alt="Klokko: Спокойные часы, пока телефон заряжается" width="100%"></p>

<p align="center">
<a href="https://github.com/vkardin/klokko/releases/latest"><img src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/button-klokko-download-ru.svg" height="46" alt="Скачать"></a>
<a href="https://vkardin.github.io/klokko/ru/"><img src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/button-klokko-site-ru.svg" height="46" alt="Сайт"></a>
</p>

<p align="center">Android 8 и новее · бесплатно · MIT<br>
<a href="README.md">English</a> · <b>Русский</b> · <a href="README.uk.md">Українська</a></p>
<!-- header:end -->

**Klokko** — спокойный экран для Android, пока телефон заряжается: циферблаты, виджеты, музыка с текстом песни в такт, погода, воздушные тревоги и график отключений света для Украины. Чисто чёрный, плавный и почти не тратит батарею.

## Установка

Скачайте `Klokko-<версия>.apk` из [последнего релиза](https://github.com/vkardin/klokko/releases/latest) и откройте его на телефоне. В первый раз Android попросит разрешить установку из браузера или файлового менеджера. Публикация в Google Play запланирована. Дальше приложение обновляется само, пока закрыто: Android один раз попросит разрешение.

Если переключатель в разделе **Доступы** серый, откройте **О приложении → ⋮ → Разрешить ограниченные настройки** и попробуйте снова. Так Android поступает со всеми приложениями, установленными из файла.

## Чем хорош Klokko

- **Спокойный.** Настоящий чёрный, мягкие цвета и тусклый красный ночной режим, который не мешает спать.
- **Открывается сам.** Поверх экрана блокировки, как только телефон встал на зарядку, или всегда, как постоянно включённый экран.
- **Бережёт батарею.** Перерисовывается ровно так часто, как нужно циферблату, а от батареи включается экономный вид.
- **Маленький.** Вообще без библиотек: всё рисуется на одном холсте средствами самого Android.

## Страницы

Проведите в сторону, чтобы сменить страницу, вверх или вниз, чтобы сменить её вид.

| Страница | Что показывает |
| --- | --- |
| Часы | 32 циферблата: стрелки, цифры, перекидные, LED, словами, двоичные, луна, ход дня и другие, плюс свой: шрифт, цвет и расположение на выбор |
| Виджеты | 18 виджетов: календарь, события, батарея, погода, будильник, мировое время, уведомления, курсы валют, качество воздуха, солнце и луна. Две перелистываемые половины или любая раскладка: удерживайте, чтобы двигать и менять размер прямо на экране |
| Погода | Три вида: всё сразу, крупно и небо |
| Музыка | Текст песни, обложка на весь экран, очередь, пластинка, спектр или свечение, с крупными кнопками, лайком, перемешиванием, повтором и перемоткой |
| Украина | Воздушные тревоги в вашей области или районе с картой и график отключений вашей группы |
| Фото | Фоторамка с часами: на весь экран, рядом или как моментальный снимок |
| Таймер | Таймер и секундомер |
| В пути | Заказы, поездки и маршруты: Glovo, Bolt, Wolt, Uklon, Google Карты, Waze и живые уведомления Android 16 |

«Музыка» и «В пути» появляются, только пока что-то играет или есть заказ, поездка или маршрут. В это время живая карточка с ходом дела видна внизу всех остальных страниц.

## Ещё

- Карточки уведомлений с быстрыми ответами, режим «Не беспокоить», пока Klokko на экране, и своя вибрация.
- Рассвет перед будильником: экран медленно теплеет и становится ярче.
- Свой поворот экрана, даже при выключенном автоповороте, и место под вырез камеры.
- Защита от выгорания, распознавание кармана, плитка в шторке и режим заставки.
- Цвета под обои или свои.
- На русском, украинском и английском.

## Разрешения

| Разрешение | Зачем |
| --- | --- |
| Доступ к уведомлениям | Музыка, тексты песен, карточки уведомлений и статус доставки |
| Календарь | Ближайшие события рядом с часами |
| Реакция на звук | Полоски и свечение идут за музыкой; микрофон Klokko не слушает |
| Уведомления, полноэкранные уведомления | Открываться поверх блокировки, когда телефон на зарядке |
| Поверх других приложений, без ограничений батареи | По желанию, чтобы автозапуск был мгновенным и надёжным |
| Интернет | Погода, тексты песен, курсы валют, тревоги и графики отключений |

Больше ничего не собирается и никуда не отправляется. Настройки остаются на телефоне.

## Откуда данные

Погода, поиск мест и качество воздуха от [Open-Meteo](https://open-meteo.com), тексты песен от [LRCLIB](https://lrclib.net), курсы валют от Национального банка Украины, воздушные тревоги от [siren.pp.ua](https://siren.pp.ua) (или [alerts.in.ua](https://alerts.in.ua) со своим токеном, [ubilling.net.ua](https://ubilling.net.ua) в запасе), графики отключений из открытых данных [Коли Є](https://vkardin.github.io/koly/ru/). Восход, закат и фаза луны считаются на телефоне.

## Сборка

Без Gradle: `build.sh` запускает aapt2, javac (Java 8), d8, выравнивает и подписывает APK. Нужны JDK, `android.jar` (API 34), `aapt2`, `d8.jar` и `apksigner.jar` в одной папке и Python 3.

```sh
git clone https://github.com/vkardin/klokko
cd klokko
TOOLS=/path/to/android-tools KS=/path/to/release.jks KS_PASS=... ./build.sh
```

APK появится в `build/Klokko-<версия>.apk`.

### Устройство проекта

| Путь | Что внутри |
| --- | --- |
| `src/main/java/.../StandbyRoot.java` | Единственный экран: страницы, жесты, карточки, поворот и вырез камеры |
| `StandbyActivity`, `NoctaDream` | Полноэкранный режим поверх блокировки и заставка |
| `ChargeWatcher`, `LaunchTile` | Автозапуск на зарядке и плитка в шторке |
| `NoctaListener` | Уведомления, музыка и статус доставки |
| `Clocks*.java`, `Widgets.java`, `WeatherFaces.java`, `Music*.java` | Циферблаты, виджеты и виды страниц |
| `Custom.java`, `Tiles.java`, `LiveCard.java` | Свои циферблаты, свободная раскладка виджетов с редактором и живая карточка |
| `Ua*.java` | Тревоги, карта областей и графики отключений |
| `SettingsActivity`, `Prefs.java` | Настройки и их ключи |
| `bridge/` | Крошечное приложение, которое переносит настройки со старого имени пакета; не публикуется |

## Участие

Сообщения об ошибках и идеи пишите в [Issues](https://github.com/vkardin/klokko/issues).

## Обратная связь и поддержка

- Ошибки и идеи: [GitHub Issues](https://github.com/vkardin/klokko/issues)
- Программа бесплатная. Если она вам помогает, её можно поддержать на [Ko-fi](https://ko-fi.com/vkardin) или [Donatello](https://donatello.to/vkardin). Звезда здесь тоже помогает.

## Лицензия

[MIT](LICENSE) © vkardin

В Klokko встроены шрифты Outfit, Onest, Unbounded, Bebas Neue, DM Serif Display и JetBrains Mono по лицензии SIL Open Font License.

<!-- project-family:start -->
## Другие программы

<p><a href="https://vkardin.github.io/video-glow/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-video-glow-ru.svg" alt="Video Glow: Мягкий свет вокруг видео в цвет кадра"></a><a href="https://vkardin.github.io/leveler/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-leveler-ru.svg" alt="Leveler: Диалоги слышно, взрывы не оглушают"></a><a href="https://vkardin.github.io/snapt/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-snapt-ru.svg" alt="Snapt: Скриншот одной клавишей, стрелки сразу поверх"></a><a href="https://vkardin.github.io/video-drift/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-video-drift-ru.svg" alt="Video Drift: Видео в окошке поверх всего остального"></a><a href="https://vkardin.github.io/koly/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-koly-ru.svg" alt="Коли Є: Когда выключат и когда включат свет"></a><a href="https://vkardin.github.io/porih/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-porih-ru.svg" alt="Поріг: Маршрут курьера до самой двери, с кодом домофона"></a><a href="https://vkardin.github.io/blackoutmode/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-blackoutmode-ru.svg" alt="BlackoutMode: Ноутбук доживает до конца отключения"></a><a href="https://vkardin.github.io/tukk/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-tukk-ru.svg" alt="Tukk: Встряхнул телефон, загорелся фонарик"></a><a href="https://vkardin.github.io/uni-homebot/ru/"><img align="top" width="33.33%" src="https://raw.githubusercontent.com/vkardin/vkardin/main/assets/readme/tile-uni-homebot-ru.svg" alt="UNI: Домашний сервер отвечает в Telegram"></a></p>

<p align="center"><a href="https://vkardin.github.io/ru/">Все программы</a> · <a href="https://github.com/vkardin">github.com/vkardin</a></p>
<!-- project-family:end -->
