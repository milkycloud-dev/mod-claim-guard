<p align="center"><img src="assets/icon.png" width="128" height="128" alt="ModClaimGuard icon"></p>

<h1 align="center">ModClaimGuard</h1>

<p align="center">Bukkit plugin for modded hybrid servers: stops griefing items from mods inside WorldGuard regions where the player is not allowed to build.</p>

<p align="center">
  <a href="https://github.com/milkycloud-dev/mod-claim-guard/actions/workflows/build.yml"><img src="https://github.com/milkycloud-dev/mod-claim-guard/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <a href="https://github.com/milkycloud-dev/mod-claim-guard/releases/latest"><img src="https://img.shields.io/github/v/release/milkycloud-dev/mod-claim-guard" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-proprietary-lightgrey" alt="License: proprietary"></a>
</p>

<p align="center"><a href="#english">English</a> | <a href="#русский">Русский</a></p>

<a id="english"></a>

## English

### Overview

On a hybrid server (NeoForge or Forge mods on top of a Bukkit core such as Mohist, Arclight or Youer) WorldGuard protects regions only from actions that go through Bukkit events. Many modded items change the world directly: a portal gun, a terraforming wand, a cannon, a hose. For WorldGuard these actions do not exist, so a region is protected from a vanilla pickaxe and open to a modded one.

ModClaimGuard closes that gap from the other side. It does not try to catch the block change. It stops the player from using a grief-capable item at a place where WorldGuard says the player cannot build, before the mod's own code runs.

### What it checks

| Situation | How it is handled |
|---|---|
| Right click on a block | the clicked block and the cell next to the clicked face |
| Click into the air | a 6-block ray; for ranged items also points along the view every 3 blocks up to 24 blocks |
| Use on an entity | the entity position |
| Block placement | the placed block, including multi-block placement |
| Listed entities placed by a player | the entity position |
| Listed projectiles | launch from inside a foreign region, and hits that land in one (shooting over a fence) |
| Bone meal tree growth | growth that crosses into a foreign region |

An item is grief-capable in this order: `allow-items` wins, then `force-deny-items`, then known vanilla cases (buckets, spawn eggs, flint and steel, fire charge, bone meal, end crystal, chorus fruit), then known harmless ones (food, music discs, boats). A modded item that is on no list is denied by default (`unknown-modded-items: deny`). Operators and players with `modclaimguard.bypass` are not checked.

### Requirements

- Java 21
- Bukkit, Spigot or Paper API 1.21, on a hybrid core with mods. On a plain Paper server the plugin has little to do.
- WorldEdit and WorldGuard 7. They are hard dependencies: without WorldGuard the plugin refuses to start instead of silently letting everything through.

### Installation

1. Download `mod-claim-guard-<version>.jar` from [Releases](https://github.com/milkycloud-dev/mod-claim-guard/releases) and put it into `plugins/`.
2. Start the server. `plugins/ModClaimGuard/config.yml` is created with a starter list for Twilight Forest, Create, Supplementaries, Alex's Mobs and Traveler's Backpack.
3. Optionally turn on `dry-run: true` for a day. Every denial is then only written to the log, which shows false positives before players see them.
4. Adjust the lists and run `/mcg reload`.

### Configuration

| Key | Default | Meaning |
|---|---|---|
| `deny-message` | Russian text | message shown on denial, `&` colour codes |
| `deny-cooldown-ms` | `3000` | minimum pause between messages to one player |
| `ray-distance` | `6.0` | ray length for clicks into the air |
| `ranged-check-distance`, `ranged-check-step` | `24.0`, `3.0` | view line check for ranged items; `0` turns it off |
| `dry-run` | `false` | log only, cancel nothing |
| `log-denials` | `true` | log every denial with player, item and position |
| `fail-open` | `true` | allow (`true`) or deny (`false`) grief items when WorldGuard fails; a loud error is logged once a minute either way |
| `guard.projectiles`, `guard.structure-grow` | `true` | projectile and tree growth checks |
| `unknown-modded-items` | `deny` | what to do with modded items that are on no list |
| `allow-items` | empty | always allowed, beats every other rule |
| `force-deny-items` | 14 items | always denied inside foreign regions |
| `ranged-items` | 9 items | items that get the view line check |
| `force-deny-entities` | 6 entities | entities that may not be placed or shot into foreign regions |

Items and entities are written as `namespace:id`, or `namespace:*` for a whole mod.

### Commands and permissions

| Command | Permission | Effect |
|---|---|---|
| `/mcg status` | `modclaimguard.admin` (op) | denials this session, dry-run counter, active mode |
| `/mcg check` | `modclaimguard.admin` | what the plugin thinks about the item in hand and the block you look at |
| `/mcg reload` | `modclaimguard.admin` | reload the config |
| none | `modclaimguard.bypass` (op) | skip all checks for this player |

### Releases

Every tag `v*` is built by GitHub Actions from this source and published in [Releases](../../releases). The build log of each release is public, so every jar can be traced to its commit.

### Design notes

- Everything runs on the main thread and only in response to a player action. There are no scheduled tasks and no packet listeners. Version 1.0 read inventories and ray traces from the Netty thread, which could deadlock with a blocking chunk load. 2.0 removed that path completely.
- The classification of every `Material` is computed once and cached. The hot path is one hash lookup with no allocations.
- On hybrid cores `setCancelled(true)` alone does not always stop `Item.use` of a mod. The listener also denies item use and block interaction explicitly.
- `EntitySpawnEvent`, `BlockFromToEvent` and `BlockFormEvent` are deliberately not used: they fire thousands of times per second.

### Known limitations

- Only WorldGuard regions are supported. GriefPrevention, Lands, Towny and similar plugins are not queried.
- Only player actions are covered. Mod machines that act on their own (block breakers, deployers, quarries) are outside the plugin's reach.
- Explosions are not handled.
- The default lists are tuned for one modpack. Other packs need their own `force-deny-items` and `ranged-items`.
- Player messages and log lines are in Russian.
- Version 2.0 has had limited testing on a live server so far. Running a day in `dry-run` first is recommended.

### License

Proprietary, all rights reserved. Official release binaries may be run unmodified on servers you operate. Copying, modifying or redistributing the code or the binaries requires written permission. Full terms: [LICENSE](LICENSE).

<a id="русский"></a>

## Русский

### Обзор

На гибридном сервере (моды NeoForge или Forge поверх Bukkit-ядра вроде Mohist, Arclight или Youer) WorldGuard защищает регионы только от действий, которые проходят через события Bukkit. Многие модовые предметы меняют мир напрямую: портальная пушка, жезл терраформинга, пушка, шланг. Для WorldGuard таких действий не существует, и регион защищён от ванильной кирки, но открыт для модовой.

ModClaimGuard закрывает эту дыру с другой стороны. Он не пытается поймать изменение блока. Он не даёт применить гриф-предмет там, где WorldGuard запрещает игроку строить, и делает это до того, как отработает код мода.

### Что проверяется

| Ситуация | Как обрабатывается |
|---|---|
| Клик по блоку | сам блок и клетка рядом с гранью, по которой кликнули |
| Клик в воздух | луч на 6 блоков; для дальнобойных предметов ещё точки вдоль взгляда каждые 3 блока, до 24 блоков |
| Применение на сущность | позиция сущности |
| Установка блока | поставленный блок, включая многоблочную установку |
| Сущности из списка, поставленные игроком | позиция сущности |
| Снаряды из списка | запуск изнутри чужого региона и попадание в него (стрельба через забор) |
| Рост дерева от костной муки | рост, который заходит в чужой регион |

Гриф-способность предмета решается по порядку: сначала `allow-items`, потом `force-deny-items`, потом известные ванильные случаи (вёдра, яйца призыва, огниво, огненный заряд, костная мука, кристалл Края, плод хоруса), потом заведомо безобидное (еда, пластинки, лодки). Модовый предмет, которого нет ни в одном списке, по умолчанию запрещается (`unknown-modded-items: deny`). Операторы и игроки с `modclaimguard.bypass` не проверяются.

### Требования

- Java 21
- API Bukkit, Spigot или Paper 1.21 на гибридном ядре с модами. На обычном Paper плагину почти нечего делать.
- WorldEdit и WorldGuard 7. Это жёсткие зависимости: без WorldGuard плагин не запускается, а не пропускает всё молча.

### Установка

1. Скачать `mod-claim-guard-<версия>.jar` из [Releases](https://github.com/milkycloud-dev/mod-claim-guard/releases) и положить в `plugins/`.
2. Запустить сервер. Появится `plugins/ModClaimGuard/config.yml` со стартовым списком для Twilight Forest, Create, Supplementaries, Alex's Mobs и Traveler's Backpack.
3. По желанию включить `dry-run: true` на сутки. Все отказы тогда только пишутся в лог, и ложные срабатывания видны раньше, чем их увидят игроки.
4. Поправить списки и выполнить `/mcg reload`.

### Настройки

| Ключ | По умолчанию | Назначение |
|---|---|---|
| `deny-message` | текст на русском | сообщение при отказе, цвета через `&` |
| `deny-cooldown-ms` | `3000` | минимальная пауза между сообщениями одному игроку |
| `ray-distance` | `6.0` | длина луча при клике в воздух |
| `ranged-check-distance`, `ranged-check-step` | `24.0`, `3.0` | проверка вдоль взгляда для дальнобойных предметов; `0` выключает |
| `dry-run` | `false` | только писать в лог, ничего не отменять |
| `log-denials` | `true` | писать в лог каждый отказ: игрок, предмет, координаты |
| `fail-open` | `true` | пропускать (`true`) или запрещать (`false`) гриф-предметы при сбое WorldGuard; громкая ошибка в лог раз в минуту в обоих случаях |
| `guard.projectiles`, `guard.structure-grow` | `true` | проверка снарядов и роста деревьев |
| `unknown-modded-items` | `deny` | что делать с модовыми предметами вне списков |
| `allow-items` | пусто | разрешено всегда, сильнее любого другого правила |
| `force-deny-items` | 14 предметов | всегда запрещено в чужих регионах |
| `ranged-items` | 9 предметов | предметы с проверкой вдоль взгляда |
| `force-deny-entities` | 6 сущностей | сущности, которые нельзя ставить и которыми нельзя стрелять в чужой регион |

Предметы и сущности пишутся как `namespace:id` или `namespace:*` на весь мод.

### Команды и права

| Команда | Право | Что делает |
|---|---|---|
| `/mcg status` | `modclaimguard.admin` (op) | отказы за сессию, счётчик режима проверки, текущий режим |
| `/mcg check` | `modclaimguard.admin` | что плагин думает о предмете в руке и о блоке под взглядом |
| `/mcg reload` | `modclaimguard.admin` | перечитать конфиг |
| нет | `modclaimguard.bypass` (op) | не проверять этого игрока |

### Релизы

Каждый тег `v*` собирается из этих исходников в GitHub Actions и публикуется в [Releases](../../releases). Лог сборки каждого релиза открыт, так что любой jar можно сверить с его коммитом.

### Устройство

- Весь код работает на главном потоке и только в ответ на действие игрока. Периодических задач и перехвата пакетов нет. Версия 1.0 читала инвентарь и пускала лучи из потока Netty, что могло кончиться взаимной блокировкой с загрузкой чанка. В 2.0 этого пути нет совсем.
- Классификация каждого `Material` считается один раз и кэшируется. На горячем пути один поиск в хэш-таблице без аллокаций.
- На гибридных ядрах одного `setCancelled(true)` мало, чтобы остановить `Item.use` мода. Обработчик дополнительно явно запрещает использование предмета и взаимодействие с блоком.
- `EntitySpawnEvent`, `BlockFromToEvent` и `BlockFormEvent` не слушаются намеренно: они срабатывают тысячи раз в секунду.

### Известные ограничения

- Поддерживаются только регионы WorldGuard. GriefPrevention, Lands, Towny и похожие плагины не опрашиваются.
- Проверяются только действия игроков. Модовые механизмы, которые работают сами (разрушители блоков, раздатчики, карьеры), плагину неподвластны.
- Взрывы не обрабатываются.
- Стартовые списки подобраны под одну сборку модов. Для другой нужны свои `force-deny-items` и `ranged-items`.
- Сообщения игрокам и строки лога на русском.
- Версия 2.0 пока мало проверялась на живом сервере. Сначала лучше погонять её сутки в `dry-run`.

### Лицензия

Проприетарная, все права защищены. Официальные сборки из релизов можно запускать без изменений на своих серверах. Копировать, изменять и распространять код или сборки можно только с письменного разрешения. Полный текст: [LICENSE](LICENSE).
