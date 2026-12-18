# [SEM] Factions — аддон для Simple Enemy Mod и SBW: Combined Arms

| Minecraft | Загрузчик     | Java |
| --------- | ------------- | ---- |
| 1.20.1    | Forge 47.4.0+ | 17   |

Версия: **1.0.0-1.20.1**

Требуется в игре: **[SEM] Simple Enemy Mod**, **SBW: Combined Arms** (`tacz_sewv`) и TaCZ. Для компиляции аддона ни SEM, ни Combined Arms не нужны: аддон работает только через id сущностей и рефлексию.

> Мод раньше назывался «[SEM] Fractions». Теперь везде **[SEM] Factions**. Внутренний modId (`sem_fractions`), пакет (`com.semfractions`) и имена конфигов остались прежними, чтобы не сломать существующие миры и настройки.

## Как это работает

* При входе игрок без фракции получает экран с тремя карточками (Russia / PMC / USA). ESC закрыт, пока выбор не сделан. Клавиши `1` / `2` / `3` — быстрый выбор. Выбор хранится по UUID в `world/data/sem_fractions.dat`.
* Все юниты SEM выбирают цели через `Mob#setTarget`. Аддон перехватывает `LivingChangeTargetEvent`: если фракция солдата совпадает с фракцией цели, цель сбрасывается.
  * Игрок → выбранная им фракция.
  * `ruunit` → Russia, `usunit` → USA.
  * `pmcunit` → фракция **владельца**. Без владельца — PMC.
* Игрок не может ранить солдат своей фракции (`protectSameFaction`).
* PMC-солдаты игрока, который состоит в другой фракции, враждебны друг другу (`hostileToOtherFactions`).
* При вступлении играет звук (по умолчанию ванильные, в конфиге можно указать любой id).

## Режимы (`serverconfig/sem_fractions-server.toml`)

| Режим    | Что делает                                                                                                      |
| -------- | --------------------------------------------------------------------------------------------------------------- |
| `BASE`   | Управлять ru/us юнитами нельзя. PMC-солдаты принадлежат фракции владельца и атакуют чужие фракции.               |
| `GLOBAL` | Игрок Russia/USA «командует» Russia/USA. |

## Автоматическая «PMC-фракция» (Combined Arms)

Выбор Russia или USA сразу создаёт в Combined Arms идентичность игрока (и блокирует её от изменений планшетом):

| Фракция | Компания | Голос | Пул имён |
| ------- | -------- | ----- | -------- |
| Russia  | `Russia` | `ru`  | RUSSIAN  |
| USA     | `USA`    | `pmc` | ENGLISH  |

## Конфиги

### `config/sem_fractions-common.toml`

| Ключ                           | По умолч. | Описание                                           |
| ------------------------------ | --------- | -------------------------------------------------- |
| selection.forceChoiceOnJoin    | true      | показывать экран выбора при входе                  |
| selection.allowChangeFaction   | false     | разрешить игрокам менять фракцию командой /faction |
| gameplay.sameFactionIsFriendly | true      | солдаты своей фракции не атакуют игрока            |
| gameplay.protectSameFaction    | true      | игрок не наносит урон своей фракции                |
| sounds.playSounds              | true      | звук при вступлении                                |
| sounds.russia / pmc / usa      | vanilla   | id звука                                           |

### `config/sem_fractions-addon.toml` (интеграция с Combined Arms)

| Ключ                           | По умолч. | Описание                                                                    |
| ------------------------------ | --------- | --------------------------------------------------------------------------- |
| conversion.convertUnits        | true      | GLOBAL: конвертировать ruunit/usunit в PMC игрока                           |
| conversion.scanIntervalTicks   | 100       | период страховочного скана вокруг игроков (20–1200)                         |
| conversion.scanRadiusBlocks    | 128       | **новое**: радиус скана вокруг игрока (16–512)                              |
| conversion.convertVehicleCrews | true      | заменять экипажи техники на месте                                           |
| conversion.engineerBecomesCommander | true | пеший инженер → `pmc_commander`                                             |
| identity.lockIdentity          | true      | возвращать название компании / голос / пул имён, если их изменили           |
| identity.russiaCompanyName     | Russia    | было «Россия»                                                               |
| identity.usaCompanyName        | USA       | было «США»                                                                  |
| visual.swapRender / tintMap    | true      | клиент: скин RU/US и цвет на карте                                          |
| vehicles.*                     | см. файл  | скины и снабжение техники                                                   |

Если у вас уже есть этот файл, значения `scanIntervalTicks` и компаний остаются прежними (новый дефолт применяется к свежим конфигам). `Россия` / `США` в старом файле читаются как `Russia` / `USA`.

### Серверные (в папке мира, `serverconfig/`)

* `sem_fractions-server.toml`: `general.mode` (`BASE` / `GLOBAL`), `base.hostileToOtherFactions`, `base.hostileRange`, `global.claimWildUnits`.
* `sem_fractions-global.toml`: `global.recruitBody` (`PANEL` / `LEGACY`), `global.convertWildUnits`, `sounds.muteAlertForFriendlies`.

В конфиге SEM оставьте `ruUnitsFriendly = false` и `usUnitsFriendly = false`, иначе эти солдаты и так дружелюбны ко всем.

## Команды

* `/faction` — открыть меню (если разрешено)
* `/faction get [игрок]`
* `/faction set <игрок> <russia|pmc|usa>` (оп)
* `/faction reset <игрок>` (оп)

## Свои эмблемы и звуки

* Эмблемы: ресурспак с файлами `assets/sem_fractions/textures/gui/emblem_russia.png`, `emblem_pmc.png`, `emblem_usa.png` (256×256, PNG с прозрачностью). Если файла нет, рисуется встроенный щит с инициалами.
* Звуки: добавьте в ресурспак `sounds.json` со своими событиями и укажите их id в конфиге.


## Лицензия

GPL-3.0
