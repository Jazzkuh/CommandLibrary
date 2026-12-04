# Brigadier Migration & Fabric/Forge Support

Plan for moving every Minecraft platform module that *can* use Mojang's Brigadier onto it, splitting `spigot` and `paper` into separate modules, and adding Fabric and (Neo)Forge support.

> API names for Paper, Fabric, and NeoForge change between Minecraft versions. Every platform snippet below is a sketch. Check it against the exact target version (26.1) before you copy it.

---

## 0. Current state

| Module | Command system | Lines in `AnnotationCommand` | Notes |
|---|---|---|---|
| `common` | – | – | Parser, executor (`String[]` → method args), resolvers, annotations |
| `spigot` | Bukkit `Command` + reflection into `commandMap` | ~270 | Compiles against **Purpur 1.20.4** and calls Paper-only APIs (`sendMessage(Component)`, `permissionMessage(Component)`). It is a Paper module in practice. Supports multi-word subcommands. |
| `velocity` | `SimpleCommand` | ~200 | No multi-word subcommands |
| `minestom` | Minestom `Command` + one `ArgumentStringArray` catch-all | ~410 | Has its own type-based `@Main` overload matching |
| `jda` | Discord | – | Out of scope |

Each platform module has its own copy of:
- subcommand routing (`execute`)
- tab completion (`tabComplete` / `suggest`)
- the `CommandException` → error message `if/else` chain (5 branches)
- `formatUsage`

The copies have already drifted apart: multi-word subcommands exist only in Spigot, and overload matching only in Minestom. Moving to Brigadier removes most of this code because Brigadier handles routing, suggestions, and permission filtering itself.

---

## 1. Target module layout

```
common      – annotations, parser, resolvers, executor, Brigadier tree builder (new)
spigot      – legacy Bukkit Command implementation, compiled against spigot-api
paper       – Brigadier via Paper's LifecycleEvents.COMMANDS (new)
velocity    – Brigadier via BrigadierCommand
fabric      – Brigadier via CommandRegistrationCallback (new)
neoforge    – Brigadier via RegisterCommandsEvent (new; or `forge`, see §8.4)
minestom    – stays on Minestom's own command API (Minestom does not use Mojang Brigadier)
jda         – unchanged
```

| Platform | Brigadier? | Why |
|---|---|---|
| Paper 1.20.6+ | ✅ | Official Brigadier command API |
| Spigot | ❌ | No Brigadier API exposed |
| Velocity | ✅ | `BrigadierCommand`. Only the built-in Brigadier argument types are allowed (no custom `ArgumentType`), which suits our design (see §3.3). |
| Fabric / NeoForge / Forge | ✅ | Vanilla `CommandDispatcher<CommandSourceStack>` |
| Minestom | ⚠️ Brigadier-like | It doesn't run Mojang Brigadier, but its own `Graph` is converted into a real Brigadier tree for the client. Use native Minestom syntaxes (§7) to get the same client-side benefits. |

---

## 2. Phase 1: Shared cleanup in `common` (no Brigadier yet)

Do this first. It is useful on its own, it shrinks every platform module, and the Brigadier work builds on it.

### 2.1 Split the executor into *resolve* and *invoke*

Today `AnnotationCommandExecutor.execute(sender, String[])` converts strings to objects and calls the method in one step. Brigadier delivers arguments from a `CommandContext` instead of a `String[]`, so split it:

```java
public record AnnotationCommandExecutor<T>(AnnotationSubCommand subCommand, AnnotationCommandImpl command) {
    // Old path (spigot, minestom): String[] → Object[]
    public Object[] resolve(AnnotationCommandSender<T> sender, String[] args) throws CommandException { ... }

    // Shared by both paths
    public void invoke(Object[] resolved) throws CommandException {
        try {
            Method method = subCommand.method();
            method.setAccessible(true);
            method.invoke(command, resolved);
        } catch (InvocationTargetException e) {
            throw new ErrorException(e.getCause().getMessage());
        } catch (Exception e) {
            throw new ErrorException(e.getMessage());
        }
    }

    // Keep for backwards compatibility
    public void execute(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        invoke(resolve(sender, args));
    }
}
```

Also move the per-argument conversion into one helper that both paths call:

```java
// in common, e.g. ArgumentResolver
static Object resolveSingle(Parameter parameter, String raw) throws CommandException {
    Class<?> type = parameter.getType();
    ContextResolver<?> resolver = Resolvers.context(type);
    if (resolver != null) {
        Object value = resolver.resolve(raw);
        if (value == null) throw new ParameterException("Cannot resolve " + raw + " for type " + type.getSimpleName());
        return value;
    }
    if (type.isEnum()) {
        try { return Enum.valueOf((Class<? extends Enum>) type, raw.toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ParameterException(...); }
    }
    throw new ContextResolverException(type.getName());
}
```

The current executor repeats the expression `method.isAnnotationPresent(Main.class) ? args[i - 1] : args[i]` five times. Compute an `offset` once at the top.

### 2.2 One error-message mapper

Replace the 3 copies of the `instanceof` chain with:

```java
// common/.../exception/CommandErrors.java
public static @Nullable String message(CommandException e) {
    return switch (e) {
        case ArgumentException a -> null; // caller shows usage
        case ContextResolverException c -> "A context resolver was not found for: " + c.getMessage();
        case ErrorException err -> "An error occurred while executing this subcommand: " + err.getMessage();
        default -> e.getMessage(); // Permission, Parameter
    };
}
```

`common` targets release 21, so pattern-matching `switch` is available.

### 2.3 One usage builder

`formatUsage` is the same in every module apart from the permission check. Move the string building into `common`:

```java
public static List<String> usageLines(String commandName,
                                      List<AnnotationSubCommand> mains,
                                      List<AnnotationSubCommand> subs,
                                      Predicate<String> hasPermission) { ... }
```

Each platform keeps only the 5 lines that send the result in its own colours/format.

### 2.4 Move command discovery into `common`

Every module has the same `init()`: scan `getMethods()` for `@Main`/`@Subcommand` and call `AnnotationCommandParser.parse`. Move it to a static `AnnotationCommandParser.parseAll(AnnotationCommandImpl)` that returns `(mains, subs)`.

**Exit criteria:** spigot, velocity, and minestom behave exactly as before, with each `AnnotationCommand` noticeably smaller.

---

## 3. Phase 2: Brigadier tree builder in `common`

### 3.1 Dependency

```kotlin
// settings.gradle.kts → repositories
maven("https://libraries.minecraft.net")

// common/build.gradle.kts
compileOnly("com.mojang:brigadier:1.3.10")
testImplementation("com.mojang:brigadier:1.3.10")
```

Use `compileOnly` because Paper, Velocity, Fabric, and NeoForge all ship Brigadier at runtime. Never shade it.

The existing modules (`spigot`, `minestom`, `jda`) never load the builder class, so they don't need Brigadier on their runtime classpath. Keep it that way: no Brigadier types in the executor's or parser's signatures.

### 3.2 The platform hook

There is one small interface. It earns its place because it has 4 implementations (paper, velocity, fabric, neoforge).

```java
public interface BrigadierPlatform<S> {
    Object unwrap(S source);                              // CommandSourceStack → Player/CommandSender/etc.
    boolean hasPermission(S source, String permission);
    void sendError(S source, String message);             // already formatted via FormattingProvider where possible
    void sendUsage(S source, List<String> lines);
}
```

### 3.3 Argument type mapping

Rule: **map to a native Brigadier type only when it's free; otherwise use `word()` plus the existing resolvers.** This keeps the public `ContextResolver`/`CompletionResolver` API unchanged, so users' custom resolvers keep working, and it works on Velocity, which forbids custom argument types.

| Java parameter | Brigadier type | Parsed by |
|---|---|---|
| `int` / `Integer` | `IntegerArgumentType.integer()` | Brigadier |
| `long` / `Long` | `LongArgumentType.longArg()` | Brigadier |
| `double` / `Double` | `DoubleArgumentType.doubleArg()` | Brigadier |
| `float` / `Float` | `FloatArgumentType.floatArg()` | Brigadier |
| `boolean` / `Boolean` | `BoolArgumentType.bool()` | Brigadier |
| `@Greedy String` | `StringArgumentType.greedyString()` | Brigadier |
| `String[]` / varargs | `greedyString()`, then `split(" ")` | Builder |
| `String` | `StringArgumentType.word()` | Brigadier |
| enum | `word()` + suggestions from `EnumSet.allOf` | `resolveSingle` (§2.1) |
| anything with a `ContextResolver` (`UUID`, `Player`, `World`, custom) | `word()` + suggestions from `CompletionResolver` | `resolveSingle` |

The client validates native numeric and boolean types and highlights errors red while the player types, with no extra code.

Optional later step (only if someone asks for selectors like `@p`/`@a`): on Paper use `ArgumentTypes.player()`, and on Fabric/NeoForge use `EntityArgument.player()` for `Player`/`ServerPlayer` parameters. Do it through an optional `BrigadierPlatform.nativeType(Class<?>)` hook that returns `null` by default.

### 3.4 Building the tree

The project compiles with `-parameters`, so `Parameter.getName()` gives real names. Use them as Brigadier argument names; they also show up in the client's syntax hints.

```java
public final class BrigadierTreeBuilder<S> {
    private final BrigadierPlatform<S> platform;

    public LiteralArgumentBuilder<S> build(AnnotationCommandImpl command,
                                          List<AnnotationSubCommand> mains,
                                          List<AnnotationSubCommand> subs) {
        LiteralArgumentBuilder<S> root = LiteralArgumentBuilder.literal(command.getCommandName());
        root.executes(ctx -> usage(ctx, command, mains, subs));          // bare "/cmd" → usage (§3.6)
        mains.forEach(m -> attach(root, m, command));                   // @Main args hang off root

        for (AnnotationSubCommand sub : subs) {
            for (String label : labels(sub)) {                          // name + each alias
                attach(root, chainLiterals(root, label.split("\\s+")), sub, command);
            }
        }
        return root;
    }
}
```

**Subcommands and aliases**
- `@Subcommand("team add")` becomes `literal("team").then(literal("add")...)`. Merge with existing children so that `team add` and `team remove` share the same `team` node. `ArgumentBuilder.then` doesn't merge by name, but `CommandNode.addChild` does. The simplest approach is to build `CommandNode`s directly (`.build()` per level, `addChild`), or keep a `Map<String, LiteralArgumentBuilder>` per level.
- Aliases: **copy the subtree** under each alias literal. Don't use `.redirect()`, because a redirect node loses its own `executes`/leaf behaviour and breaks suggestions for nodes that have no children.

**Arguments and `@Optional`**

Optional parameters are trailing by convention. Chain the parameters (`a1 → a2 → a3`) and put `.executes(...)` on:
- the last required node (or on the subcommand literal itself if there are none)
- every optional node after it.

This is how Brigadier models optional arguments. The `executes` callback knows how many arguments exist at its depth, so missing optionals become `null` without try/catch.

```java
private int run(CommandContext<S> ctx, AnnotationSubCommand sub, AnnotationCommandImpl cmd, int presentArgs) {
    S source = ctx.getSource();
    Object sender = platform.unwrap(source);
    Parameter[] params = sub.method().getParameters();

    if (!params[0].getType().isInstance(sender)) {
        platform.sendError(source, "You are not allowed to execute this command.");
        return 0;
    }

    Object[] resolved = new Object[params.length];
    resolved[0] = sender;
    try {
        for (int i = 1; i < params.length; i++) {
            if (i > presentArgs) { resolved[i] = null; continue; }             // missing @Optional
            resolved[i] = fromContext(ctx, params[i]);
        }
        new AnnotationCommandExecutor<>(sub, cmd).invoke(resolved);
        return 1;
    } catch (CommandException e) {
        String msg = CommandErrors.message(e);
        if (msg == null) usage(ctx, ...); else platform.sendError(source, msg);
        return 0;
    }
}

private Object fromContext(CommandContext<S> ctx, Parameter p) throws CommandException {
    Class<?> t = p.getType();
    if (isNative(t)) return ctx.getArgument(p.getName(), boxed(t));
    String raw = ctx.getArgument(p.getName(), String.class);
    if (t == String.class) return raw;
    if (t.isArray()) return raw.split(" ");     // ponytail: String[] only; typed arrays if anyone needs them
    return ArgumentResolver.resolveSingle(p, raw);
}
```

Keep the "wrong sender type" check (for example a `Player` method run from console) at runtime, as shown above, instead of in `.requires()`. With `.requires()`, the console would only see "Unknown command" instead of a useful message.

**Permissions**

```java
node.requires(src -> sub.permission() == null || platform.hasPermission(src, sub.permission()));
```

Commands the sender may not use are then **left out of the tree sent to the client**: no tab-completion leaks, and no hand-written filtering. On the root literal, require "any main or any sub permitted", the same logic as `VelocityCommand.hasPermission` today.

Caveat: on Paper/Fabric/NeoForge, `requires` is evaluated when the command tree is sent to the client. If a permission changes at runtime, resend the tree: `player.updateCommands()` on Paper, `server.getCommands().sendCommands(player)` on mods. Document this for users of LuckPerms and similar plugins (LuckPerms already does it on Paper).

**Suggestions for `word()` arguments**

```java
arg.suggests((ctx, builder) -> {
    String remaining = builder.getRemainingLowerCase();
    for (String s : completions(param, ctx.getSource())) {
        if (s.toLowerCase().startsWith(remaining)) builder.suggest(s);
    }
    return builder.buildFuture();
});
```

Here `completions(...)` uses the existing lookup order: `@Completion("name")`, then `Resolvers.completion(type)`, then the enum constants. `CompletionResolver` takes an `AnnotationCommandSender<T>` built from `platform.unwrap(source)`, so existing resolvers work unchanged.

### 3.5 What `@Main` overloads become

Two `@Main` methods with different parameter types (for example `(Player, int)` and `(Player, String)`) end up as sibling argument nodes under root. Brigadier tries siblings in order and takes the first that parses. A native `integer()` node rejects `"abc"`, so it falls through to the `word()` sibling. **Register native-typed siblings before `word()` siblings.** This replaces Minestom's hand-written `isArgCompatibleWithType`.

Two overloads that are both `word()`-backed (for example `Player` vs `World`) can't be told apart. Brigadier picks the first one. Detect this at build time and log a warning.

Literal children always beat argument children for the same input, so `/cmd reload` still picks `@Subcommand("reload")` over `@Main(String)`.

### 3.6 Keeping the usage message

By default Brigadier answers incomplete input with "Unknown or incomplete command". To keep the current yellow usage list, add `.executes(ctx -> usage(...))` to **every node that has no executor of its own**: the root, intermediate literals like `team`, and required-argument nodes before the last required one.

Type errors on native args, such as `/cmd give abc` where an `int` is expected, show Brigadier's own red message ("Invalid integer 'abc'"). That is a **visible behaviour change**. It is arguably an improvement, but call it out in the changelog.

### 3.7 Unit tests (no server needed)

Brigadier is plain Java, so the whole tree can be tested in `common` against a fake source:

```java
record FakeSource(Object sender, Set<String> perms, List<String> out) {}

@Test public void optionalArgsAndSubcommands() throws Exception {
    CommandDispatcher<FakeSource> d = new CommandDispatcher<>();
    d.register(new BrigadierTreeBuilder<>(fakePlatform).build(new TestCommand(), ...));

    d.execute("test team add bob", src);
    assertEquals("added bob", lastCall);

    d.execute("test give 5", src);            // optional second arg missing → null
    assertNull(lastSecondArg);

    assertTrue(d.getCompletionSuggestions(d.parse("test te", src)).get().getList()
                .stream().anyMatch(s -> s.getText().equals("team")));
}
```

One test class covering subcommands, multi-word subcommands, aliases, `@Optional`, `@Greedy`, enums, permissions, and overloads gives every Brigadier platform its regression coverage.

**Exit criteria:** tests pass and no platform module has been touched yet.

---

## 4. Phase 3: Velocity (first real platform)

This is the smallest change, so it validates the builder before the larger ports.

```java
public void register(CommandManager manager) {
    LiteralArgumentBuilder<CommandSource> tree = new BrigadierTreeBuilder<>(VelocityPlatform.INSTANCE)
            .build(this, mainCommands, subCommands);
    BrigadierCommand command = new BrigadierCommand(tree);
    CommandMeta meta = manager.metaBuilder(command).aliases(allAliases()).build();
    manager.register(meta, command);
}
```

- `VelocityPlatform`: `unwrap` = identity (the source is the `CommandSource`), `hasPermission` = `source.hasPermission`, `sendError` = `source.sendMessage(formattingProvider.formatError(...))`.
- Delete `velocity/utils/StringUtils.java`, `suggest()`, `hasPermission(Invocation)`, and the routing in `execute()`.
- `AnnotationCommand` stops implementing `SimpleCommand`. **This breaks the API** for anyone who registered it as a `SimpleCommand` themselves. `register(CommandManager)` stays the same.
- Velocity forwards Brigadier trees to the client, so proxy commands now get proper client-side highlighting too.

---

## 5. Phase 4: Split `spigot` / `paper`

### 5.1 `spigot`: make it real Spigot

| Change | Why |
|---|---|
| `compileOnly("org.spigotmc:spigot-api:1.21.x-R0.1-SNAPSHOT")` instead of Purpur, repo `https://hub.spigotmc.org/nexus/content/repositories/snapshots/` | Compile errors whenever Paper-only API is used |
| Add `api("net.kyori:adventure-platform-bukkit:4.x")` | Spigot has no `sendMessage(Component)`. Wrap senders with `BukkitAudiences.create(plugin).sender(sender).sendMessage(component)` |
| `permissionMessage(Component)` → `setPermissionMessage(String)` (or drop it) | Paper-only API |
| `SpigotCommandLoader.init(JavaPlugin)` creates and stores the `BukkitAudiences` | Audiences need the plugin instance |
| Keep the `commandMap` reflection (`getServer().getClass().getDeclaredField("commandMap")`) | Spigot has no public alternative. This is the one acceptable reflection hack. |

The `FormattingProvider` interface stays the same because it already returns Adventure `Component`s.

Routing, tab completion, and the multi-word subcommand logic stay as they are (after the Phase 1 cleanup). This module is now the "works everywhere Bukkit" fallback.

### 5.2 `paper`: new, Brigadier-native

```kotlin
// paper/build.gradle.kts
dependencies {
    api(project(":common"))
    api(project(":spigot"))      // reuse Player/World/GameMode resolvers (see 5.3)
    compileOnly("io.papermc.paper:paper-api:<target>-R0.1-SNAPSHOT")
}
// repo: https://repo.papermc.io/repository/maven-public/
```

```java
public void register(JavaPlugin plugin) {
    LiteralCommandNode<CommandSourceStack> node =
            new BrigadierTreeBuilder<>(PaperPlatform.INSTANCE).build(this, mainCommands, subCommands).build();

    plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
            event.registrar().register(node, description(), allAliases()));
}
```

- `PaperPlatform.unwrap(stack)`: `stack.getExecutor() != null ? stack.getExecutor() : stack.getSender()`. This makes `/execute as @p run yourcmd` pass the right `Player`.
- `hasPermission`: `stack.getSender().hasPermission(perm)`.
- `sendError` / `sendUsage`: `stack.getSender().sendMessage(Component)`, which is native on Paper.
- The `COMMANDS` event fires again on `/minecraft:reload`. The handler is idempotent, so that's fine.
- Registration has to happen while the plugin is enabling (`onEnable`) or in a `PluginBootstrap`. Document that `register` can't be called later, for example from a scheduled task. That's a difference from the Spigot module.
- No more reflection.

### 5.3 Sharing the Bukkit resolvers

The three resolvers (`PlayerResolver`, `WorldResolver`, `GameModeResolver`) only use the Bukkit API, so they work on both.

- **Recommended:** `paper` depends on `spigot`, and `PaperCommandLoader.loadResolvers()` calls `SpigotCommandLoader.loadResolvers()`.
  - Pro: zero duplication.
  - Con: Paper users also see `com.jazzkuh.commandlib.spigot.AnnotationCommand` and could import the wrong one. The package names make the mistake obvious.
- **Alternative:** copy the 3 files (~70 lines) into `paper`. Pick this if you want `paper` to have no trace of the legacy module.

Don't create a third `bukkit-common` module for 70 lines.

### 5.4 Build config changes

```kotlin
// settings.gradle.kts
include("common", "spigot", "paper", "velocity", "minestom", "jda", "fabric", "neoforge")

// build.gradle.kts – release level
if (project.name in listOf("spigot", "paper", "common")) options.release.set(21)
```

---

## 6. Phase 5: Fabric + NeoForge/Forge

### 6.1 Mappings: why one shared codebase works

From Minecraft **26.1**, Mojang ships the game jar unobfuscated, so Fabric and NeoForge both compile against the same Mojang names (`CommandSourceStack`, `ServerPlayer`, `Commands`, …). The platform code can therefore be **identical on both loaders**; only the registration hook and the permission backend differ.

How to share it, from simplest:
1. **Duplicate the ~40-line platform class** in `fabric` and `neoforge`. Recommended to start with. This is the least build plumbing.
2. A `mod-common` source set compiled against vanilla (Loom's `splitEnvironmentSourceSets` or Architectury Loom). Only worth it once the shared mod code grows past roughly 100 lines, for example when native `EntityArgument` mapping is added.

If you need to support versions **before** 26.1 (obfuscated), use Architectury Loom (`dev.architectury.loom`) with a `common` + `fabric` + `neoforge` setup. Expect the build matrix to double for each extra Minecraft version, and only take that on if users actually ask for it.

### 6.2 Gradle isolation

Loom and ModDevGradle each want control over the project they're applied to.
- **Don't** let the root `subprojects {}` block apply `java-library`/toolchain settings that clash with them. Either move the shared config into a `plugins { }`-based convention (`buildSrc` or `pluginManagement`), or exclude these two modules: `subprojects { if (name in listOf("fabric", "neoforge")) return@subprojects; ... }`.
- Add `pluginManagement { repositories { maven("https://maven.fabricmc.net/"); maven("https://maven.neoforged.net/releases") ; gradlePluginPortal() } }` to `settings.gradle.kts`.
- Mod modules need `include(project(":common"))` (Loom's jar-in-jar) or a shaded `common`, so that the library ships inside the mod jar. Users then depend on just the `fabric`/`neoforge` artifact.
- **JitPack:** Loom builds are heavy and JitPack sometimes times out on them. Try it, but have a fallback: publish these two modules from `build.yml` to GitHub Packages or a Maven repo.

### 6.3 `fabric`

```java
public void register() {
    CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
        LiteralCommandNode<CommandSourceStack> node = dispatcher.register(
                new BrigadierTreeBuilder<>(FabricPlatform.INSTANCE).build(this, mainCommands, subCommands));
        for (String alias : allAliases()) {
            dispatcher.register(Commands.literal(alias).redirect(node));   // root alias: redirect is fine here, the target has children/executes
        }
    });
}
```

- `unwrap`: `source.getEntity()` if it's a `ServerPlayer`, otherwise `source` itself. Users declare `ServerPlayer` or `CommandSourceStack` as the first method parameter.
- `hasPermission`: with `fabric-permissions-api` (`me.lucko:fabric-permissions-api`) present, `Permissions.check(source, perm, 2)`. Otherwise fall back to an op-level check. Load the class behind a `FabricLoader.getInstance().isModLoaded("fabric-permissions-api-v0")` guard so it stays an *optional* dependency.
- `sendError`: `source.sendFailure(Component)`. Note that this is a **Minecraft** `Component`, not an Adventure one. `FormattingProvider` returns Adventure, so either:
  - **recommended:** add `adventure-platform-mod` (KyoriPowered) and send via `MinecraftServerAudiences.of(server).audience(source)`, or
  - serialize with `GsonComponentSerializer` → `Component.Serializer.fromJson(...)` (fragile across versions).
- Resolvers: `ServerPlayerResolver` (`server.getPlayerList().getPlayerByName`) and `ServerLevelResolver` (by `ResourceLocation` id). Getting the server: store the `MinecraftServer` from `ServerLifecycleEvents.SERVER_STARTING` in a static field in `FabricCommandLoader`.
- **Client commands** (`ClientCommandRegistrationCallback`) are out of scope. Add them later if requested.

### 6.4 `neoforge` (or `forge`)

```java
public void register(IEventBus gameBus) {   // NeoForge.EVENT_BUS
    gameBus.addListener((RegisterCommandsEvent event) -> {
        var dispatcher = event.getDispatcher();
        var node = dispatcher.register(new BrigadierTreeBuilder<>(NeoForgePlatform.INSTANCE).build(this, mainCommands, subCommands));
        allAliases().forEach(a -> dispatcher.register(Commands.literal(a).redirect(node)));
    });
}
```

- **Permissions gotcha:** NeoForge's `PermissionAPI` requires every `PermissionNode` to be **declared up front** in `PermissionGatherEvent.Nodes`. A string permission can't just be checked ad hoc. While parsing commands, collect every `@Permission` value into a set, register one `PermissionNode<Boolean>` per string in the gather event (default resolver = op level 2), and look nodes up by name in `hasPermission`. Permission strings like `myplugin.admin` must be valid node names (`namespace.path`); validate at parse time and fail fast.
- `sendError`: same as Fabric. Use `adventure-platform-mod`, which supports NeoForge too.
- Get the server from `ServerStartingEvent`.

### 6.5 Forge vs NeoForge

| | NeoForge | Forge (MinecraftForge) |
|---|---|---|
| Ecosystem | Where most modders moved after 2023 | Still maintained, smaller share |
| Command code | `RegisterCommandsEvent` on `NeoForge.EVENT_BUS` | Same event, on `MinecraftForge.EVENT_BUS` |
| Permissions | `PermissionAPI` (node pre-registration) | `PermissionAPI` (same idea) |
| Build plugin | ModDevGradle | ForgeGradle |

The command code is about 95% the same; the difference is imports and the Gradle plugin. **Start with NeoForge.** Add a `forge` module by copying it (~40 lines) only if a user asks.

---

## 7. Phase 6: Minestom

### 7.1 Research findings

I checked the jar the project builds against (`net.minestom:minestom:2026.05.17c-26.1.1`):

- **It contains no Mojang Brigadier.** There are zero `com.mojang.brigadier` classes in the jar, and Brigadier isn't pulled in as a dependency.
- Minestom has its **own command engine** that works like Brigadier:
  - `net.minestom.server.command.Graph` / `GraphImpl` hold the command tree.
  - `GraphConverter` turns that graph into the vanilla *Declare Commands* packet. **The client gets a real Brigadier tree**, so it can highlight syntax and validate as the player types, even though the server doesn't run Brigadier.
  - `CommandParser` / `CommandParserImpl` do the server-side parsing.
- Native argument types that line up with the vanilla ones:
  - `ArgumentInteger`, `ArgumentLong`, `ArgumentDouble`, `ArgumentFloat`
  - `ArgumentBoolean`, `ArgumentWord`, `ArgumentString`, `ArgumentStringArray`, `ArgumentEnum`, `ArgumentLiteral`
  - `ArgumentUUID`, `ArgumentEntity` (selectors), `ArgumentResourceLocation`, `ArgumentTime`, `ArgumentColor`, `ArgumentItemStack`, `ArgumentBlockState`, and more
- Useful `Command` API:
  - `addSyntax(executor, Argument...)`
  - `addConditionalSyntax(condition, executor, Argument...)`: a per-syntax permission check
  - `addSubcommand(Command)`
  - `setCondition(CommandCondition)`
  - `setDefaultExecutor(...)`
  - `Argument.setSuggestionCallback(...)`
  - `Argument.setCallback(...)`: runs on invalid input
- Neither the official docs ([minestom.net/docs/feature/commands](https://minestom.net/docs/feature/commands)) nor a web search turned up any maintained library that bridges Minestom and Mojang Brigadier.

**What the library does today:** it registers one `ArgumentStringArray("params")` catch-all and routes by hand. To the client every command looks like `/<cmd> <params...>`, so the client shows no per-argument syntax hints, highlighting, or validation.

### 7.2 Options

| Option | What it means | Verdict |
|---|---|---|
| **A. Native Minestom syntaxes** | Build one Minestom `CommandSyntax` per annotated method using native `Argument`s, the same mapping as the Brigadier builder in §3. `GraphConverter` turns it into a real client-side Brigadier tree. | **Recommended.** You get all the client-side benefits through Minestom's own supported API, with no new dependency. |
| B. Bundle Mojang Brigadier on Minestom | Run our own `CommandDispatcher` alongside Minestom: intercept commands, then build and send the Declare Commands packet and tab-complete responses ourselves. | **No.** It duplicates Minestom's `GraphConverter` and parser, depends on packet internals that change every Minecraft version, and fights Minestom's `CommandManager`. |
| C. Keep the catch-all | Only do the Phase 1 cleanup. | Fallback if A gets cut for time. Clients still see `<params...>`. |

### 7.3 Option A in detail: a `MinestomTreeBuilder` that mirrors §3

The builder can't share code with `BrigadierTreeBuilder`, because the types are different. It should follow **the same mapping rules**, so behaviour matches across platforms.

**Type mapping**

| Java parameter | Minestom argument |
|---|---|
| `int` / `long` / `double` / `float` | `ArgumentType.Integer/Long/Double/Float(name)` |
| `boolean` | `ArgumentType.Boolean(name)` |
| `@Greedy String`, `String[]` | `ArgumentType.StringArray(name)`, joined or kept as an array |
| `String` | `ArgumentType.Word(name)` |
| enum | `ArgumentType.Enum(name, type).setFormat(LOWER_CASED)`. The client gets the enum values as suggestions automatically. |
| `UUID` | `ArgumentType.UUID(name)` |
| `Player` (registered resolver) | **Start with** `Word` + suggestion callback + `PlayerResolver` (same as other platforms). Optional upgrade: `ArgumentType.Entity(name).onlyPlayers(true).singleEntity(true)` for selectors. |
| other `ContextResolver` types | `Word` + `setSuggestionCallback` wrapping `CompletionResolver`; parsed with `resolveSingle` (§2.1) |

**Structure**

- **Subcommands:**
  - Single word: `ArgumentType.Literal("reload")` as the first argument of the syntax. Simpler than a child `Command` per subcommand.
  - Multi-word: chain several literals.
  - Aliases: use `ArgumentType.Word("sub").from("reload", "rl")`, which accepts a fixed set of words, so the alias doesn't duplicate the whole syntax.
- **`@Main`:** a syntax whose arguments start directly after the command name. Root aliases still use the existing reflection on `name`/`aliases`/`names`. Better: use the `Command(String name, String... aliases)` constructor, now that the name is known before `super(...)` gets called. Read `@Command` from a static helper and drop the reflection and the `plexus-utils` dependency.
- **`@Optional`:** register one syntax per allowed argument count: required arguments, then required + 1 optional, and so on. Use this instead of `Argument.setDefaultValue`, because Minestom's default values are awkward with `null` and with optionals in the middle of a syntax.
- **Permissions:** `addConditionalSyntax((sender, input) -> permitted(sender, sub), executor, args...)`.
  - Minestom checks the condition when building the graph for a player (`input == null`), so commands the player can't use are hidden from the client, just like `.requires()` in Brigadier.
  - It also checks the condition when the command runs.
  - Keep the command-level `setCondition` for the "all mains need a permission" case that exists today.
  - When permissions change at runtime, call `player.refreshCommands()`.
- **Executor:** `(sender, ctx) -> run(sender, sub, ctx)`. Read values with `ctx.get(argument)`, convert `Word` values through `resolveSingle`, then `invoke` (§2.1). Errors go through `CommandErrors` (§2.2) and `FormattingProvider`, the same as everywhere else.
- **Usage on bad input:**
  - `setDefaultExecutor(this::formatUsage)` handles a bare or unmatched command.
  - For a wrong type, call `Argument.setCallback((sender, ex) -> ...)` on resolver-backed `Word` args to send the `ParameterException` message. Native number arguments already fail on the client side.
- **Overloads:** Minestom picks the first syntax that matches, the same as Brigadier, so the §3.5 rule applies: register native-typed syntaxes before `Word` ones. This **removes** `canCommandHandleArgs` and `isArgCompatibleWithType`, about 110 lines.

**What gets deleted:**
- the `ArgumentStringArray` catch-all
- `fixArguments` (the `\u0000` hack)
- manual routing in `execute` and `suggest`
- `findMatchingMainCommand` and its type sniffing
- the `utils/StringUtils.copyPartialMatches` copy

The expected size is about 150 lines, down from about 410.

**Things that stay:**
- `LoggingConsoleSender`, `MinestomTerminal`, and `TerminalColorConverter`. They have nothing to do with parsing.
- `Permissable` / `PermissionProvider`, now called from conditions.
- The debug logging.

### 7.4 Testing Minestom without a client

Minestom can run headless in a JUnit test (`MinecraftServer.init()`, or the `minestom-testing` `Env` if the target version ships it). Run `MinecraftServer.getCommandManager().execute(sender, "cmd sub 5")` and assert the side effects, using the same scenarios as the Brigadier tests in §3.7. To check what the client would receive, inspect `commandManager.createDeclareCommandsPacket(player)`: each annotated method should produce its own typed nodes instead of a single `params` string array.

### 7.5 Smaller cleanup that applies whichever option you pick

- Use the Phase 1 helpers: `CommandErrors`, `usageLines`, `parseAll`, `resolve`/`invoke`.
- If you take option C, port Spigot's multi-word matching (`matchLength`/`collapse`) into a shared `SubcommandMatcher` in `common`. Option A doesn't need it, because literals handle multi-word subcommands.

---

## 8. Recommended order & checkpoints

| # | Phase | Ships | Risk |
|---|---|---|---|
| 1 | Shared cleanup (§2) | Nothing user-visible | Low. Pure refactor. Verify by running each platform once. |
| 2 | Tree builder + tests (§3) | Nothing user-visible | Low. Fully unit-tested without a server. |
| 3 | Velocity (§4) | Brigadier on proxies | Low. Small module. Breaking: no longer a `SimpleCommand`. |
| 4a | Spigot on `spigot-api` + `BukkitAudiences` (§5.1) | Spigot actually supported | Medium. Needs a test on a real Spigot server. |
| 4b | New `paper` module (§5.2) | Brigadier on Paper | Low. New module, nothing breaks. |
| 5 | Fabric + NeoForge (§6) | Mod support | Medium–high, mostly in the build (Loom, publishing). |
| 6 | Minestom native syntaxes (§7, option A) | Typed client-side syntax, highlighting, and validation on Minestom; multi-word subcommands | Medium. Rewrites the biggest module, but test it headless (§7.4). |

Do each phase as its own PR. Phases 1–2 must merge before anything else; 3, 4, and 5 are independent of each other after that.

## 9. Breaking changes to put in the changelog

1. `velocity.AnnotationCommand` no longer implements `SimpleCommand`.
2. Paper users must move from the `spigot` artifact to `paper` to get Brigadier. The `spigot` artifact keeps working on Paper, as before.
3. On Brigadier platforms, wrong argument types show Brigadier's red client-side error instead of the library's `ParameterException` message (native types only; resolver-backed types still use `FormattingProvider`).
4. `SpigotCommandLoader` needs an `init(JavaPlugin)` call for `BukkitAudiences`.
5. On NeoForge, permission strings must be valid `namespace.path` node names.

## 10. Testing checklist per platform

- [ ] `/cmd` with no args: `@Main` runs, or usage is shown
- [ ] Single and multi-word subcommands, plus their aliases
- [ ] Root command aliases (from `@Alias` on `@Main`)
- [ ] `@Optional` trailing args, both given and omitted
- [ ] `@Greedy String` keeps spaces
- [ ] Enum argument: suggestions and case-insensitive parsing
- [ ] `@Completion("name")` custom suggestions
- [ ] Player argument: suggestions plus unknown-player error message
- [ ] Permission: a command without permission is hidden from tab-complete **and** rejected when typed
- [ ] Player-only command run from console gives a readable error
- [ ] Exception thrown inside a command method shows the `ErrorException` message, not a stack trace in chat
- [ ] (Paper/mods) `/execute as <player> run cmd` unwraps to that player
- [ ] (Paper) `/minecraft:reload` doesn't duplicate or lose commands
