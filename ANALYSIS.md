# Анализ репозитория ForgeMultipart (GTNH fork)

**Объект анализа:** `Max-Haswell/ForgeMultipart`, ветка `arena/637613e9-forgemultipart`, коммит `6336307` («Remove Scala (#70)»), рабочее дерево чистое.
**Дата анализа:** 2026-12-30.
**Метод:** статический аудит кода, документации, сборочной обвязки и CI; сопоставление заявленных в документации контрактов с фактическим кодом; метрики по исходникам.
**Ограничение:** в этой среде нет JDK (`java: command not found`) и нет доступа к `nexus.gtnewhorizons.com` / `services.gradle.org` (SSL-обрыв), поэтому сборка, юнит-тесты и `runFunctionalTestServer` **не запускались**. Всё, что требует исполнения, помечено как «требует проверки».
**Статус:** замечания из §6 разобраны в §11 — часть исправлена в коде, часть принята с обоснованием; проверить изменения сборкой нужно на машине с JDK и доступом к GTNH Nexus.

---

## 1. Краткое резюме (TL;DR)

ForgeMultipart (FMP) — API для «мультиблочных» блоков Minecraft 1.7.10/Forge: одно блок-пространство, в котором живёт до 250 независимых частей (`TMultiPart`), а класс тайла собирается **в рантайме** под набор возможностей этих частей (ASM-миксины). Репозиторий — форк GT New Horizons, в котором недавно полностью удалили Scala-API (2.1.0) и оставили ровно два Scala-моста для Extra Utilities.

Это **зрелая, необычно дисциплинированная** кодовая база для моддинга 1.7.10: подробные Javadoc-контракты, ABI-тест по скану реального модпака, двухуровневые тесты (unit + Forge functional), ноль `TODO/FIXME`, ноль `System.out`/`printStackTrace` в main. Главные риски — не «грязный код», а **цена замороженных контрактов**: статическое состояние без полной очистки жизненного цикла, рантайм-генерация байткода, «магические» числа сетевого протокола и очень дорогая в поддержке документация-как-контракт.

| Ось | Оценка (1–5) | Комментарий |
| --- | --- | --- |
| Архитектура и связность | 4 | Ясные слои (`multipart` ↔ `microblock`), но есть god-классы и цикл `multipart` ↔ `asm` |
| Качество кода | 4 | Единый стиль, javadoc почти на каждом публичном члене, минимум «мусора»; минусы — размер классов и защитное программирование «пятнами» |
| Тесты | 4.5 | 359 unit-тестов + 312 functional-тестов Forge, ABI-гейт, Scala-гейт; нет прогона в этой среде |
| Документация | 5 | 26 md-файлов, таблица API, 20 компилируемых примеров; риск расхождения с кодом |
| Эксплуатация/сопровождение | 3.5 | Тяжёлая сборочная обвязка (GTNH-плагины, Jabel, Gradle 9.7.1), статическое состояние, непроверяемая в песочнице сборка |

**Вердикт:** проект в хорошем состоянии для нишевого форка; блокирующих дефектов при статическом чтении не найдено. Найдено 12 замечаний, из которых 2 стоит закрыть до релиза (уборка статических карт по жизненному циклу игрока/мира и наблюдаемость при повреждении `multipart.dat`), остальные — технический долг и hardening.

---

## 2. Паспорт проекта

| Параметр | Значение |
| --- | --- |
| Назначение | API мультичастей для Minecraft 1.7.10 / Forge 10.13.4.1614 |
| Идентификатор мода | `ForgeMultipart` (группа пакетов `codechicken`) |
| Версия API | 2.1.0 (Scala-API удалён), Java-API с 2.0.0 |
| Язык/байткод | Java с современным синтаксисом через Jabel, байткод Java 8 (`release 8`, class version 52) |
| Сборка | Gradle 9.7.1 (wrapper), `com.gtnewhorizons.gtnhconvention` 2.0.34, `gtnhsettingsconvention` 2.0.34 |
| Ключевые зависимости | `api`: CodeChickenCore 1.5.3; `compileOnly`: Angelica 2.2.32, CubicChunks 0.1.22-alpha, Postea 1.2.7, GTNHLib 0.11.54; dev: Hodgepodge, NEI |
| Тесты | JUnit 5.11.4; отдельный source set `functionalTest` + запуск Forge-сервера |
| История | 1 коммит в клоне (история сжата), тегов нет, ветки `master` + рабочая |

---

## 3. Архитектура

### 3.1. Слои и пакеты

```
codechicken.multipart            — ядро: части, тайл-контейнер, реестр, генератор, сеть, планировщик
codechicken.multipart.asm        — рантайм-генерация композитных тайлов и миксинов (ASM)
codechicken.multipart.handler    — прокси, пакетные хендлеры (SPH/CPH), save/load, события
codechicken.multipart.minecraft  — встроенные части (факелы, кнопки, рычаги, провода)
codechicken.multipart.scalatraits— интерфейсы-«трейты» (имена сохранены ради ABI)
codechicken.multipart.mixin      — Sponge-миксины для раннего рендера (1 файл)
codechicken.microblock           — микроблоки: формы, материалы, рецепты, рендер
codechicken.microblock.handler   — прокси, пакеты, события микроблоков
codechicken.microblock.compat    — мосты (Angelica, Postea, CubicChunks, MCPC)
```

Фактический граф зависимостей (по `import` между пакетами): `microblock → multipart` — 46 рёбер (естественное направление), обратно `multipart → microblock` — только 2. То есть слои в целом не перевёрнуты. Единственный настоящий цикл — `multipart ↔ multipart.asm` (3 и 2 ребра): генератор композитов вызывает фабрику миксинов, а фабрика — реестр частей. Для проекта такого типа это терпимо, но именно этот цикл делает `TileMultipart` и `MultipartGenerator` трудно тестируемыми изолированно.

### 3.2. Как это работает (ключевые механизмы)

1. **Композитный тайл под возможности частей.** `MultipartGenerator.generateCompositeTile(...)` собирает `BitSet` трейтов из маркеров (`IFacePart`, `TRedstoneTile`, …), затем `MultipartMixinFactory` генерирует и определяет класс-наследник `TileMultipart`, реализующий нужные интерфейсы. При изменении набора частей тайл пересоздаётся, состояние переносится `copyFrom/loadFrom`.
2. **Java-трейты вместо Scala.** `JavaTraitRegistration` переписывает обычный Java-класс в пару «интерфейс-контракт + `$class`-реализация», генерирует аксессоры полей (`name()`, `name_$eq`), обрабатывает `super`-вызовы и `@SideOnly`. Scala-трейт отвергается по `ScalaSignature`.
3. **Реестр частей и сетевые ID.** `MultiPartRegistry` держит `typeMap`/`nameMap`, массивы `idNames`/`idFactories`, согласует карту ID при хендшейке (`writeIDMap`), отсутствующие на клиенте типы приводят к дисконнекту с сообщением.
4. **Сохранение и загрузка.** Части сериализуются в `parts`-список NBT (`id` + `save/load`); при загрузке чанка `MultipartSaveLoad` подменяет `TileNBTContainer` на настоящий `TileMultipart`; индексы частей восстанавливаются через `loadedPartIndices`.
5. **Сеть.** `MultipartSPH` копит апдейты по координатам за тик, отправляет их пачками (тип 3) и полные описания новых чанков (тип 2); `MultipartCPH` разбирает их и строит клиентские тайлы.
6. **Планировщик тиков.** `TickScheduler` — расширения мира/чанка (`WorldExtension`/`ChunkExtension` из CCC), хранит отложенные и случайные тики, переносит их при перемещении тайла и сохраняет `schedTime` в `multipart.dat`.
7. **Микроблоки.** Отдельная подсистема: `MicroblockClass` (грани/углы/рёбра/столбы/полые), `MicroMaterialRegistry` (числовые ID на сессию + имена как персистентная идентичность), окклюзия `MicroOcclusion`, рецепты пилы, рендер.

---

## 4. Метрики

| Метрика | Значение |
| --- | --- |
| Исходники main | 190 файлов, 17 043 строки |
| Unit-тесты | 83 класса, 359 `@Test` |
| Functional-тесты | 65 классов, 312 `@Test` (реальный Forge-сервер) |
| Примеры API | 20 файлов, все существуют и связаны из `docs/` |
| Документация | 26 `.md`, 2 084 строки |
| Объявления типов | 197 |
| Публичные методы (объявления) | ~1 305 |
| Javadoc-блоки | 689; строк комментариев ~1 190 (7 % кода) |
| `TODO/FIXME/XXX/HACK` в main | 0 |
| `System.out/err`, `printStackTrace` в main | 0 |
| `@Deprecated` | 8 (все с указанием замены) |
| Scala в main | 3 класса: 2 моста + строка-причина отказа (`JavaTraitRegistration`) |
| Самые крупные классы | `StackAnalyser` 902, `TileMultipart` 878, `ASMMixinCompiler` 625, `TickScheduler` 459 |
| ABI-фикстура | 999 строк, скан 243 jar-ов пака GTNH daily-910 |

---

## 5. Сильные стороны

1. **Контракты зафиксированы тестами, а не обещаниями.** `AbiResolutionTest` резолвит каждую ссылку из скана 243 мод-JAR-ов в скомпилированные классы; `ScalaReferenceTest` байтовым поиском по `.class` доказывает, что Scala осталась ровно в двух мостах; `compileJavaApiExamples` компилирует все примеры из `docs/` против dev-jar без Scala.
2. **Двухуровневое тестирование.** Unit-тесты не требуют Minecraft, functional-тесты поднимают настоящий Forge-сервер, проверяют JUnit-XML, дампы сгенерированных классов и падают, если генерация пуста или содержит Scala.
3. **Документация как продукт.** `docs/API.md` — таблица «задача → API → гайд → пример», отдельно перечислены внутренние хуки и поддерживаемые операции. Все 20 упомянутых примеров физически существуют (проверено скриптом).
4. **Дисциплина совместимости.** В `docs/migration/DIVERGENCES.md` ведётся реестр отличий от Scala-эталона с указанием причины; «магические» особенности поведения (например, `UnsupportedOperationException("empty.max")` в `getExplosionResistance`, повторный вызов `findTile` в обработчике удаления) не «случайны», а сохранены осознанно.
5. **Отсутствие мусора.** Нет `TODO`, отладочного вывода, забытых `printStackTrace`; каждый `@Deprecated` имеет javadoc с заменой.
6. **Java 8 как жёсткая граница.** Проверка исходников не нашла API новее Java 8 (`List.of`, `Stream.toList`, `String.strip` и т. п. отсутствуют), `record/sealed` не используются, `options.release = 8` для примеров.

---

## 6. Находки и риски

Severity: **H** — стоит исправить до релиза, **M** — технический долг/риск при росте нагрузки, **L** — стиль/наблюдаемость. Комбинированная метка `M/H` означает «средний сейчас, высокий при multiplayer/долгой сессии».

### F1. Статические карты сетевого слоя не чистятся по жизненному циклу игрока — **M/H**

`MultipartSPH` держит три статических `HashMap` (`src/main/java/codechicken/multipart/handler/MultipartSPH.java:38,40,42`):

```java
private static final Map<World, Map<BlockCoord, MCByteStream>> updateMap   = new HashMap<>();
private static final Map<Integer, Set<ChunkCoordIntPair>> chunkWatchers    = new HashMap<>();
private static final Map<Integer, List<ChunkCoordIntPair>> newWatchers     = new HashMap<>();
```

`onWorldUnload` чистит только `updateMap` (строка 78), `newWatchers` очищается целиком в конце каждого тика (строка 115). А `chunkWatchers` удаляется **только** по `ChunkWatchEvent.UnWatch` (`MultipartSPH.java:165–176`). В `MultipartEventHandler` есть обработчик `playerLoggedOut`, но он чистит лишь `ControlKeyModifer.map()` (`MultipartEventHandler.java:33`) — про `chunkWatchers` там ничего нет.

Последствия, которые стоит проверить в игре:
- при выходе игрока без события UnWatch набор остаётся в статике до конца жизни JVM;
- ключ — `EntityPlayer.getEntityId()` **без мира**: при переходе между измерениями в 1.7.10 сущность игрока пересоздаётся с новым ID, старый набор остаётся навсегда, а координаты чанков в разных мирах совпадают, поэтому возможны ложные «уже отправлено» и лишние/пропущенные описания;
- счётчик ID растёт, карта неограниченно накапливает записи на долгоживущем сервере.

Как проверить: лог размера `chunkWatchers` при `playerLoggedOut` / `PlayerEvent.Clone` / `ServerTravelToDimensionEvent`; в идеале — очистка по этим событиям и ключ `(worldId, entityId)`.

### F2. Повреждение `multipart.dat` проглатывается без следа — **M**

`TickScheduler.WorldTickScheduler.load()` (`TickScheduler.java:194–201`):

```java
try (FileInputStream in = new FileInputStream(saveFile())) {
    loadTag(CompressedStreamTools.readCompressed(in));
} catch (Exception e) {
    // Keep the world-time fallback for missing or unreadable saved schedules.
    loadTag(new NBTTagCompound());
}
```

Откат поведения на время мира — осознанное решение (зафиксировано в `DIVERGENCES.md`), но **отсутствие записи в лог** означает: битый файл молча сдвигает `schedTime`, а отложенные тики частей начинают считаться от другого нуля. Для отладки «редстоун сломался после перезапуска» это худший из возможных режимов. Минимум — `logger.warn` с исключением при не-`FileNotFoundException`.

### F3. Строковый протокол ошибок `"DC: "` — **L/M**

`MultipartCPH.handlePacket` распознаёт «управляемый дисконнект» по префиксу в тексте исключения (`MultipartCPH.java:46`):

```java
if (e.getMessage() != null && e.getMessage().startsWith("DC: ")) { ... }
```

Это неявный межмодульный контракт через текст сообщения: любое изменение формулировки в глубине кода ломает обработку, а случайное исключение с таким префиксом приведёт к дисконнекту вместо краша с диагностикой. Лучше отдельный тип исключения (`MultipartDisconnectException`).

### F4. Несогласованные гарантии против `null` — **L/M**

- `setPartList(null)` **разрешён** и оставляет `partList == null` (`TileMultipart.java:80–82`), после чего `jPartList()` вернёт `null`, а `forEachPart`, `getLightValue`, `writeToNBT` бросят `NPE` (`TileMultipart.java:144`, `274`, `648`).
- `TickScheduler.scheduleTick`/`loadRandomTick` разыменовывают `part.tile()` без проверки (`TickScheduler.java:425, 446`), тогда как соседний `onTileMoved` аккуратно проверяет `world == null` и `instanceof WorldTickScheduler` (`TickScheduler.java:433–441`). Один и тот же класс защищается от неинициализированного состояния выборочно.
- `TileMultipart.handlePacket` адресует части по индексу: индекс за пределами списка давал `IndexOutOfBoundsException` (краш клиента) вместо диагностируемого отказа, а для типа 254 тайл дополнительно резолвился дважды (`TileMultipart.java:826–840`).

Это не баги «по спецификации» (поведение частично задокументировано), но это ловушки для потребителей API и источник трудноуловимых крашей. Стоит либо запретить `null` явно (`Objects.requireNonNull`), либо сделать все обходы списка null-безопасными в одном месте.

### F5. Линейный поиск тика на каждое планирование — **M (производительность)**

`ChunkTickScheduler.scheduleTick` перебирает весь список тиков чанка (`TickScheduler.java:257–272`), чтобы найти существующую запись для той же части. При плотном редстоуне и сотнях частей на чанк это O(n²) на тик. Плюс `PartTickEntry` не имеет `equals/hashCode`, а сравнение в разных местах делается то через `Objects.equals` (строка 259), то через `==` (`receiveMoved`, строка 277) — семантика различается, хотя `TMultiPart` не переопределяет `equals`, и сегодня это эквивалентно. Замена `List` на `LinkedHashMap<TMultiPart, PartTickEntry>` даёт O(1) без изменения порядка.

Замена `List` на `LinkedHashMap` **недопустима без смены контракта**: `TickSchedulerEqualityRegressionTest` фиксирует, что равные части делят одну запись, а часть вправе переопределить `equals` без `hashCode`; кроме того, `SavedTickLoadingFunctionalTest` читает поле `tickList` рефлексией как `List`. Структура оставлена, разница `equals`/`==` задокументирована в коде, а стоимость сканирования ограничена числом запланированных частей одного чанка. `MAINTAINERS.md` требует измерять производительность (JFR-профиль, 5 прогонов) — это точка для измерения, а не для слепой замены структуры.

### F6. `.git-blame-ignore-revs` ссылается на коммит, которого нет — **L (информационно)**

Файл содержит `6b18eca613ddece54a44d27ac40fc7b62826f3a7`, но `git cat-file -t` отвечает «could not get object info»: в клоне ровно **один** коммит. То есть история сжата/перезаписана, и файл игнорирования reformat-коммита сейчас бесполезен. Если сжатие истории — намеренное (публикация снапшота), файл стоит либо удалить, либо восстановить полную историю; иначе `git blame` будет вести себя не так, как ожидают мейнтейнеры.

### F7. CI использует плавающие ссылки на чужие workflow/actions — **M (supply chain)**

`.github/workflows/build-and-test.yml`:

- `uses: GTNewHorizons/GTNH-Actions-Workflows/.github/workflows/build-and-test.yml@master` — внешний workflow по плавающей ветке;
- `actions/checkout@v5`, `actions/setup-java@v5`, `gradle/actions/setup-gradle@v5`, `actions/upload-artifact@v4` — теги, не SHA.

Для публичного проекта с релизами разумнее пиннинг по commit-SHA (как минимум для workflow из другого репозитория) и Dependabot для обновления. Отдельно: триггеры — только `master/main/release/**`, поэтому работа в ветке `arena/...` CI не запускает.

### F8. Рантайм-генерация байткода — главный источник сложности — **M (архитектурный)**

`StackAnalyser` (902 строки) + `ASMMixinCompiler` (625) + `MixinClassGenerator` + `JavaTraitRegistration` — это, по сути, собственный компилятор трейтов. Ограничения жёсткие и задокументированы (`MAINTAINERS.md`: запрет `InnerClasses`, `string switch`, статических инициализаторов, `long/double` в старых путях, primitive `NEWARRAY` не поддерживается). Цена: любое расширение языка трейтов = правка анализатора стека; ошибки видны как `VerifyError`/`LinkageError` на рантайме, а не на компиляции. Смягчает риск то, что есть дампы сгенерированных классов, functional-тесты и `ServerReflectionSafetyFunctionalTest`. Радикальных улучшений тут нет; реалистичный шаг — держать «золотые» дампы сгенерированных классов в репозитории и диффить их в CI.

### F9. God-классы и перегруженные ответственности — **M (сопровождение)**

`TileMultipart` (878 строк) одновременно: хранилище списка частей, жизненный цикл размещения/удаления, сетевые пакеты (253/254), рейтрейс, NBT, конверсия блоков, реестр render ID, статические хелперы. `MicroMaterialRegistry` (403) совмещает реестр, ID-карту, иконки и прочность пилы. Это следствие того, что публичные имена заморожены ABI-тестом: разделение возможно только через делегирование с сохранением фасада, а не через перенос методов. Оценивать как принятую цену, но фиксировать при планировании рефакторинга: без ABI-гейта такие правки не пройдут.

### F10. Замороженные «странности» имён — **L (осознанная цена)**

`MultipartCompatiblity` (опечатка), `ControlKeyModifer`, `MaterialRenderHelper$`, `partList()`, `getIdMap()`, сеттеры `_$eq`, `Tags.VERSION`. Каждое имя связано с чужими модами или генерируемым кодом. Это правильно задокументировано (`ControlKeyModifer`: «The misspelling in the class name is the published one»), поэтому находка — не дефект, а напоминание: **переименование невозможно без нового major-релиза и плана миграции**.

### F11. «Магические» числа протокола и лимиты — **L**

- лимит 250 частей на тайл, проверяется `AssertionError`-ом (`TileMultipart.java:446`);
- типы пакетов `253`/`254` (`TileMultipart.java:826`), терминатор `255`, сентинел `Integer.MAX_VALUE` в `MultipartCPH.handleCompressedTileData`;
- индекс части в потоке — `writeByte(partList.indexOf(part))`, при отсутствии части запишется `-1`/`255`.

Числа не собраны в одном месте и не описаны как формат. Для протокола, который читают сторонние моды (Schematica, ForgeRelocation и др.), стоит завести `docs/PROTOCOL.md` с таблицей типов и лимитов — это дешево и снимает вопросы при отладке рассинхрона.

### F12. Зависшие deprecated-мосты и «Remaining work» — **L/M (планирование)**

`MAINTAINERS.md` пункт 2 перечисляет запланированное удаление: `TileMultipart.partList()`, `MicroMaterialRegistry.getIdMap()`, `MaterialRenderHelper$`, `registerParts(IPartFactory, ...)`. Сейчас в коде 8 `@Deprecated`-членов; удаление заблокировано единственным потребителем — Extra Utilities 1.2.12. Это корректно оформленный, но бессрочный долг: стоит зафиксировать критерий (дата/версия пака) и завести issue, иначе мосты переживут и 2.2, и 2.3.

---

## 7. Сводная таблица находок

| # | Находка | Severity | Область | Усилие |
| --- | --- | --- | --- | --- |
| F1 | Статические карты `chunkWatchers` без очистки по логауту/смене измерения | M/H | сеть/утечки | S |
| F2 | Молчаливый откат при повреждении `multipart.dat` | M | планировщик/наблюдаемость | XS |
| F3 | Строковый протокол `"DC: "` | L/M | сеть | S |
| F4 | Несогласованные null-гарантии (`setPartList(null)`, `scheduleTick`, `handlePacket`) | L/M | ядро | S |
| F5 | O(n) поиск тика в чанке, разная семантика сравнения | M | производительность | S |
| F6 | «Висячая» ссылка в `.git-blame-ignore-revs` | L | репозиторий | XS |
| F7 | Плавающие ссылки на workflow/actions в CI | M | supply chain | S |
| F8 | Рантайм-компилятор трейтов как источник сложности | M | архитектура | L |
| F9 | God-классы `TileMultipart`, `StackAnalyser`, `ASMMixinCompiler` | M | сопровождение | L |
| F10 | Замороженные опечатки/Scala-имена в публичном API | L | API | — |
| F11 | Магические числа протокола/лимиты без единого описания | L | документация | S |
| F12 | Deprecated-мосты Extra Utilities без срока удаления | L/M | планирование | M |

---

## 8. Что проверено и чего проверить нельзя

Проверено статически:
- наличие и работоспособность ссылочной целостности: все 20 примеров из `docs/` существуют; `@Mod`-аннотаций ровно 3, как заявлено в `MAINTAINERS.md`;
- удалённые Scala-члены (`renderID_$eq`, `operate(`, `loadParts(`, `getOrConvertTile2`, `reduceMOP`, `partList_$eq`, `.MODULE$`) в main отсутствуют;
- Scala-ссылки в main — ровно 3 класса, как утверждает `ScalaReferenceTest`;
- отсутствие API/синтаксиса новее Java 8;
- отсутствие `TODO`/отладочного вывода в main;
- согласованность пакетного графа и отсутствие «перевёрнутых» зависимостей, кроме `multipart ↔ asm`.

Не проверено (нужен JDK + сеть до GTNH Nexus):
```
./gradlew spotlessApply checkstyleTest build     # unit-тесты + ABI + примеры API
./gradlew runFunctionalTestServer                # 312 functional-тестов на Forge-сервере
./gradlew clean build && ./gradlew runFunctionalTestServer   # чистая проверка (как в MAINTAINERS)
```
Отдельно требуют клиента (см. `docs/migration/MANUAL_CHECKS.md`): рендер, старт клиента, старые миры, мультиплеер, GPU-вывод — headless-прогоны их не заменяют.

---

## 9. Приоритизированные рекомендации

**P0 — до ближайшего релиза**
1. Добавить очистку `MultipartSPH.chunkWatchers`/`newWatchers` по `PlayerLoggedOutEvent`, `PlayerEvent.Clone` и смене измерения; ключ сделать `(dimension/worldId, entityId)` (F1).
2. Логировать неудачное чтение `multipart.dat` с исключением, оставив откат поведения (F2).

**P1 — в течение цикла**
3. Ввести типизированное исключение вместо префикса `"DC: "` (F3).
4. Привести null-контракты к одному стилю: `Objects.requireNonNull` в `setPartList`, null-безопасные обходы в `forEachPart`/NBT-записи, проверки в `scheduleTick`/`loadRandomTick` (F4).
5. Переписать `ChunkTickScheduler.tickList` на `LinkedHashMap` с единой семантикой сравнения (F5); прогнать JFR-профиль из `MAINTAINERS.md` до/после.
6. Пиннинг CI-workflow и actions по SHA, включить Dependabot (F7).

**P2 — технический долг**
7. `docs/PROTOCOL.md`: типы пакетов, терминаторы, лимит 250 частей, формат индексов (F11).
8. «Золотые» дампы сгенерированных классов в CI как раннее предупреждение регрессий ASM-генератора (F8).
9. Зафиксировать критерий удаления мостов Extra Utilities и `MaterialRenderHelper$` (F12), чтобы пункт 2 из `MAINTAINERS.md` не остался вечным.
10. Решить судьбу `.git-blame-ignore-revs`: восстановить историю или убрать файл (F6).

---

## 10. Куда смотреть дальше

| Вопрос | Файлы |
| --- | --- |
| Жизненный цикл части и тайла | `src/main/java/codechicken/multipart/TileMultipart.java`, `TMultiPart.java` |
| Генерация композитов и трейтов | `src/main/java/codechicken/multipart/MultipartGenerator.java`, `asm/*` |
| Сеть | `handler/MultipartSPH.java`, `handler/MultipartCPH.java`, `PacketScheduler.java` |
| Сохранение/загрузка | `handler/MultipartSaveLoad.java`, `MultipartHelper.java`, `TileMultipart.createFromNBT` |
| Тики и редстоун | `TickScheduler.java`, `scalatraits/TRedstoneTile.java`, `RedstoneInteractions.java` |
| Микроблоки | `codechicken/microblock/*` (формы, `MicroMaterialRegistry`, `MicroOcclusion`, `MicroRecipe`) |
| Контракты совместимости | `docs/migration/MAINTAINERS.md`, `DIVERGENCES.md`, `src/test/fixtures/abi/*` |
| Проверки перед релизом | `docs/migration/MANUAL_CHECKS.md`, `docs/RELEASE_NOTES.md` |

---

## 11. Статус устранения замечаний

Изменения внесены в этой ветке. Сборка и тесты в песочнице не запускались (нет JDK и доступа к GTNH Nexus), поэтому
перед слиянием нужен прогон `./gradlew spotlessApply checkstyleTest build` и `./gradlew runFunctionalTestServer`.

| # | Что сделано | Файлы | Статус |
| --- | --- | --- | --- |
| F1 | Добавлены `MultipartSPH.forgetPlayer(EntityPlayer)` и `MultipartSPH.onServerStopped()`; вызываются из `MultipartEventHandler.playerLoggedOut` и `MultipartMod.serverStopped`. Состояние игрока удаляется при выходе, всё сетевое состояние — при остановке сервера, до того как следующий мир начнёт раздавать entity ID заново. Тест: `MultipartSPHStateTest`, сценарии в игре — новый раздел `MANUAL_CHECKS.md` | `handler/MultipartSPH.java`, `handler/MultipartEventHandler.java`, `handler/MultipartMod.java`, `src/test/.../handler/MultipartSPHStateTest.java`, `docs/migration/MANUAL_CHECKS.md` | Исправлено; ключ по `entityId` и `PlayerEvent.Clone` оставлены как есть (новый объект игрока читает только свой ID, очистка при клонировании дала бы ложное отсутствие «уже отправлено») — остаточный риск требует проверки в игре |
| F2 | `TickScheduler.WorldTickScheduler.load()` различает отсутствующий файл и повреждённый: второй пишет `warn` с исключением. `save()` переведён на try-with-resources, добавлена защита от `parent == null` | `TickScheduler.java` | Исправлено |
| F3 | Новый `MultipartDisconnectException` (с сохранением префикса `DC: ` и методом `reason()`); `TileCache.findTile` бросает его; `MultipartCPH` ловит тип, а строковый префикс оставлен как совместимость со старыми jar-ами; индексы частей за пределами списка в `TileMultipart.handlePacket` теперь дают дисконнект вместо `IndexOutOfBoundsException` | `MultipartDisconnectException.java` (новый), `TileCache.java`, `handler/MultipartCPH.java`, `TileMultipart.java`, `src/test/.../MultipartDisconnectExceptionTest.java`, `src/test/.../handler/MultipartCPHDisconnectReasonTest.java` | Исправлено |
| F4 | `TickScheduler.scheduleTick`/`loadRandomTick` бросают `IllegalStateException` с названием операции и части; `getWriteStream` — `IllegalArgumentException` вместо записи индекса `255`; javadoc обновлён. `setPartList(null)` оставлен разрешённым: это зафиксировано `TileMultipartLoadingTest` и клиентским functional-тестом | `TickScheduler.java`, `TileMultipart.java`, `src/test/.../TickSchedulerBindingRegressionTest.java` | Исправлено, кроме `setPartList(null)` — принято как зафиксированный контракт |
| F5 | Структура хранения тиков не менялась (см. обоснование в §6), в `receiveMoved` добавлен комментарий об осознанном сравнении по идентичности; семантика зафиксирована в `MAINTAINERS.md` | `TickScheduler.java`, `docs/migration/MAINTAINERS.md` | Принято с обоснованием; оптимизация — только после профилирования |
| F6 | Проверено через GitHub API: коммит `6b18eca` существует в upstream («[ci skip] spotlessApply with the new settings»). В песочнице история сжата до одного коммита, поэтому ссылка «висячая» только здесь | — | Ложная тревога среды, изменений не требуется |
| F7 | `build-and-test.yml` пиннится по commit-SHA: reusable workflow GTNH, `checkout`, `setup-java`, `setup-gradle`, `upload-artifact`; добавлен комментарий, как обновлять. Сгенерированные `label-test*.yml` не тронуты — они перезаписываются генератором Label-Sync; тем же SHA запинен `release-tags.yml`, который запускается с правами на создание релиза | `.github/workflows/build-and-test.yml`, `.github/workflows/release-tags.yml` | Исправлено |
| F8 | Рантайм-компилятор трейтов оставлен как есть; ограничения и точки регрессии уже покрыты дампами и functional-тестами. «Золотые» дампы сгенерированных классов — предложение на будущее, без кода | — | Принято как архитектурный риск |
| F9 | God-классы не разрезались: публичные имена заморожены `AbiResolutionTest`, правка без прогона ABI-гейта опаснее пользы | — | Принято как технический долг |
| F10 | Замороженные имена/опечатки не трогались (это и есть контракт совместимости) | — | Принято |
| F11 | Новый `docs/PROTOCOL.md`: канал, типы 1/2/3, под-пакеты `253`/`254`/`255`, карта ID и ширина ID, лимиты, поведение при рассинхроне, кэши состояния | `docs/PROTOCOL.md` (новый) | Исправлено |
| F12 | В `MAINTAINERS.md` зафиксирован критерий удаления мостов Extra Utilities (скан без `extrautilities-1.2.12.jar`) и порядок удаления одним изменением | `docs/migration/MAINTAINERS.md` | Исправлено |

### Версия релиза

Первый релиз форка публикуется под тегом **`v2`**, при этом версия самого мода остаётся **`2.0.0`**. Причина: пак и
аддоны объявляют диапазон `ForgeMultipart@[2.0.0,)` (`docs/API.md`, `docs/api/*`), а имя тега в роли версии мода дало бы
строку `v2`, которая в сравнении FML ниже `2.0.0`, и зависимые моды перестали бы грузиться. Поэтому
`generateGradleTokenClass` в `gradle.properties` отключён, а `codechicken.multipart.Tags` и `src/main/resources/mcmod.info`
содержат литерал `2.0.0` (порядок обновления — в `MAINTAINERS.md`, раздел *Release versioning*). Тег при этом задаёт имя
GitHub-релиза и имя файла: `ForgeMultipart-v2.jar`, `ForgeMultipart-v2-dev.jar`, `ForgeMultipart-v2-sources.jar`.

### Что изменилось в поведении

Все изменения поведения занесены в [реестр отличий](docs/migration/DIVERGENCES.md) шестью строками: типизированный
дисконнект и границы индексов, однократный резолв тайла при удалении, `IllegalStateException` для несвязанной части,
`IllegalArgumentException` в `getWriteStream`, журналирование нечитаемого `multipart.dat`, очистка состояния watch при
выходе игрока и остановке сервера.

### Что осталось проверить на машине со сборкой

1. `./gradlew spotlessApply checkstyleTest build` — форматирование (правки писались вручную, spotless может переставить
   переносы), checkstyle, юнит-тесты, ABI-гейт, компиляция примеров API.
2. `./gradlew runFunctionalTestServer` — 312 functional-тестов, включая `MultipartEventHandlerFunctionalTest`
   (рефлексия по `updateMap`/`newWatchers`/`chunkWatchers`), `SavedTickLoadingFunctionalTest` (рефлексия по `tickList`) и
   `TileCacheFunctionalTest` (текст дисконнекта `DC: Client multipart @...`).
3. В игре: раздел «Player and world lifecycle» в [MANUAL_CHECKS.md](docs/migration/MANUAL_CHECKS.md) — выход и
   переподключение игрока, смена измерения, перезапуск сервера, повреждённый `multipart.dat`, принудительный рассинхрон.
4. Релиз: раздел `v2` в [RELEASE_NOTES.md](docs/RELEASE_NOTES.md) добавлен (новый тип дисконнекта, очистка состояния
   при выходе игрока и остановке сервера); тег `v2` публикует workflow `release-tags.yml`, версия мода при этом
   остаётся `2.0.0` — см. «Версия релиза» выше.
