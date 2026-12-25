package com.ultikits.plugins.worlds.conversation;

import com.ultikits.plugins.worlds.service.WorldService;
import com.ultikits.ultitools.scheduling.Scheduler;
import com.ultikits.ultitools.text.Arg;
import com.ultikits.ultitools.text.Messages;
import com.ultikits.ultitools.text.Text;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.conversations.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * World creation wizard using Bukkit Conversation API.
 * Features 60-second timeout and multi-step prompts.
 *
 * @author wisdomme
 * @version 2.0.0
 */
public class WorldCreateConversation implements ConversationAbandonedListener {
    
    private static final int TIMEOUT_SECONDS = 60;

    /**
     * The one legal-world-name pattern for this module, shared by every command handler and
     * conversation prompt that needs to know whether a name is well-formed before acting on it.
     */
    public static final Pattern WORLD_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,32}$");
    
    private static final String KEY_WORLD_NAME = "world_name";
    private static final String KEY_WORLD_TYPE = "world_type";
    private static final String KEY_ENVIRONMENT = "environment";
    private static final String KEY_GENERATE_STRUCTURES = "generate_structures";
    private static final String KEY_SEED = "seed";
    
    private final WorldService worldService;
    private final Messages messages;
    private final Scheduler scheduler;
    private final Plugin plugin;

    public WorldCreateConversation(WorldService worldService, Messages messages, Scheduler scheduler) {
        this.worldService = worldService;
        this.messages = messages;
        this.scheduler = scheduler;
        this.plugin = Bukkit.getPluginManager().getPlugin("UltiTools");
    }
    
    /**
     * Begin the conversation with a player.
     */
    public void beginConversation(Player player) {
        Conversation conversation = new ConversationFactory(plugin)
                .withModality(true)
                .withFirstPrompt(new WorldNamePrompt())
                .withEscapeSequence("cancel")
                .withTimeout(TIMEOUT_SECONDS)
                .withLocalEcho(false)
                .addConversationAbandonedListener(this)
                .buildConversation(player);
        
        player.sendMessage("");
        messages.send(player, text("wizard.header"));
        messages.send(player, text("wizard.cancel_hint"));
        player.sendMessage("");
        
        conversation.begin();
    }
    
    @Override
    public void conversationAbandoned(ConversationAbandonedEvent event) {
        if (!event.gracefulExit()) {
            if (event.getCanceller() instanceof InactivityConversationCanceller) {
                send(event.getContext(), "wizard.timeout");
            } else {
                send(event.getContext(), "wizard.cancelled");
            }
        }
    }
    
    /**
     * Step 1: Ask for world name.
     */
    private class WorldNamePrompt extends ValidatingPrompt {
        
        @Override
        public String getPromptText(ConversationContext context) {
            return prompt(context, "wizard.enter_name");
        }
        
        @Override
        protected boolean isInputValid(ConversationContext context, String input) {
            if (!WORLD_NAME_PATTERN.matcher(input).matches()) {
                return false;
            }
            
            // Check if world already exists
            return Bukkit.getWorld(input) == null;
        }
        
        @Override
        protected String getFailedValidationText(ConversationContext context, String invalidInput) {
            if (!WORLD_NAME_PATTERN.matcher(invalidInput).matches()) {
                return prompt(context, "wizard.invalid_name");
            }
            return prompt(context, "wizard.world_exists");
        }
        
        @Override
        protected Prompt acceptValidatedInput(ConversationContext context, String input) {
            context.setSessionData(KEY_WORLD_NAME, input);
            return new EnvironmentPrompt();
        }
    }
    
    /**
     * Step 2: Ask for world environment (dimension).
     */
    private class EnvironmentPrompt extends ValidatingPrompt {
        
        private final Map<String, World.Environment> environmentMap = new HashMap<>();
        
        public EnvironmentPrompt() {
            environmentMap.put("1", World.Environment.NORMAL);
            environmentMap.put("normal", World.Environment.NORMAL);
            environmentMap.put("2", World.Environment.NETHER);
            environmentMap.put("nether", World.Environment.NETHER);
            environmentMap.put("3", World.Environment.THE_END);
            environmentMap.put("end", World.Environment.THE_END);
            environmentMap.put("the_end", World.Environment.THE_END);
        }
        
        @Override
        public String getPromptText(ConversationContext context) {
            return prompt(context, "wizard.select_environment", Arg.text("normal", text("environment.normal")),
                    Arg.text("nether", text("environment.nether")), Arg.text("end", text("environment.the_end")));
        }
        
        @Override
        protected boolean isInputValid(ConversationContext context, String input) {
            return environmentMap.containsKey(input.toLowerCase());
        }
        
        @Override
        protected String getFailedValidationText(ConversationContext context, String invalidInput) {
            return prompt(context, "wizard.invalid_environment");
        }
        
        @Override
        protected Prompt acceptValidatedInput(ConversationContext context, String input) {
            context.setSessionData(KEY_ENVIRONMENT, environmentMap.get(input.toLowerCase()));
            return new WorldTypePrompt();
        }
    }
    
    /**
     * Step 3: Ask for world type (terrain generation).
     */
    private class WorldTypePrompt extends ValidatingPrompt {
        
        private final Map<String, WorldType> typeMap = new HashMap<>();
        
        public WorldTypePrompt() {
            typeMap.put("1", WorldType.NORMAL);
            typeMap.put("normal", WorldType.NORMAL);
            typeMap.put("2", WorldType.FLAT);
            typeMap.put("flat", WorldType.FLAT);
            typeMap.put("3", WorldType.AMPLIFIED);
            typeMap.put("amplified", WorldType.AMPLIFIED);
            typeMap.put("4", WorldType.LARGE_BIOMES);
            typeMap.put("large", WorldType.LARGE_BIOMES);
            typeMap.put("large_biomes", WorldType.LARGE_BIOMES);
        }
        
        @Override
        public String getPromptText(ConversationContext context) {
            return prompt(context, "wizard.select_type", Arg.text("normal", text("type.normal")),
                    Arg.text("flat", text("type.flat")), Arg.text("amplified", text("type.amplified")),
                    Arg.text("large", text("type.large_biomes")));
        }
        
        @Override
        protected boolean isInputValid(ConversationContext context, String input) {
            return typeMap.containsKey(input.toLowerCase());
        }
        
        @Override
        protected String getFailedValidationText(ConversationContext context, String invalidInput) {
            return prompt(context, "wizard.invalid_type");
        }
        
        @Override
        protected Prompt acceptValidatedInput(ConversationContext context, String input) {
            context.setSessionData(KEY_WORLD_TYPE, typeMap.get(input.toLowerCase()));
            return new StructuresPrompt();
        }
    }
    
    /**
     * Step 4: Ask whether to generate structures.
     */
    private class StructuresPrompt extends ValidatingPrompt {
        
        private final List<String> yesValues = Arrays.asList("y", "yes", "true", "1", "是");
        private final List<String> noValues = Arrays.asList("n", "no", "false", "0", "否");
        
        @Override
        public String getPromptText(ConversationContext context) {
            return prompt(context, "wizard.generate_structures");
        }
        
        @Override
        protected boolean isInputValid(ConversationContext context, String input) {
            String lower = input.toLowerCase();
            return yesValues.contains(lower) || noValues.contains(lower);
        }
        
        @Override
        protected String getFailedValidationText(ConversationContext context, String invalidInput) {
            return prompt(context, "wizard.invalid_yn");
        }
        
        @Override
        protected Prompt acceptValidatedInput(ConversationContext context, String input) {
            context.setSessionData(KEY_GENERATE_STRUCTURES, yesValues.contains(input.toLowerCase()));
            return new SeedPrompt();
        }
    }
    
    /**
     * Step 5: Ask for world seed (optional).
     */
    private class SeedPrompt extends StringPrompt {
        
        @Override
        public String getPromptText(ConversationContext context) {
            return prompt(context, "wizard.enter_seed");
        }
        
        @Override
        public Prompt acceptInput(ConversationContext context, String input) {
            if (input != null && !input.isEmpty() && !input.equalsIgnoreCase("random")) {
                context.setSessionData(KEY_SEED, input);
            }
            return new ConfirmPrompt();
        }
    }
    
    /**
     * Step 6: Confirm creation.
     */
    private class ConfirmPrompt extends ValidatingPrompt {
        
        private final List<String> yesValues = Arrays.asList("y", "yes", "true", "1", "是", "confirm");
        private final List<String> noValues = Arrays.asList("n", "no", "false", "0", "否", "cancel");
        
        @Override
        public String getPromptText(ConversationContext context) {
            String worldName = (String) context.getSessionData(KEY_WORLD_NAME);
            World.Environment env = (World.Environment) context.getSessionData(KEY_ENVIRONMENT);
            WorldType type = (WorldType) context.getSessionData(KEY_WORLD_TYPE);
            Boolean structures = (Boolean) context.getSessionData(KEY_GENERATE_STRUCTURES);
            String seed = (String) context.getSessionData(KEY_SEED);
            
            return String.join("\n", prompt(context, "wizard.confirm_header"),
                    prompt(context, "wizard.confirm_name", Arg.string("value", worldName)),
                    prompt(context, "wizard.confirm_env", Arg.text("value", getEnvironmentName(env))),
                    prompt(context, "wizard.confirm_type", Arg.text("value", getTypeName(type))),
                    prompt(context, "wizard.confirm_structures", Arg.text("value", text(structures ? "common.yes" : "common.no"))),
                    prompt(context, "wizard.confirm_seed", Arg.text("value", seed == null ? text("common.random") : Text.plain(seed))),
                    "", prompt(context, "wizard.confirm_question"));
        }
        
        @Override
        protected boolean isInputValid(ConversationContext context, String input) {
            String lower = input.toLowerCase();
            return yesValues.contains(lower) || noValues.contains(lower);
        }
        
        @Override
        protected String getFailedValidationText(ConversationContext context, String invalidInput) {
            return prompt(context, "wizard.invalid_yn");
        }
        
        @Override
        protected Prompt acceptValidatedInput(ConversationContext context, String input) {
            if (yesValues.contains(input.toLowerCase())) {
                return new CreateWorldPrompt();
            }
            send(context, "wizard.cancelled");
            return Prompt.END_OF_CONVERSATION;
        }
    }
    
    /**
     * Final step: Create the world.
     */
    private class CreateWorldPrompt extends MessagePrompt {
        
        @Override
        public String getPromptText(ConversationContext context) {
            return prompt(context, "wizard.creating");
        }
        
        @Override
        protected Prompt getNextPrompt(ConversationContext context) {
            String worldName = (String) context.getSessionData(KEY_WORLD_NAME);
            World.Environment env = (World.Environment) context.getSessionData(KEY_ENVIRONMENT);
            WorldType type = (WorldType) context.getSessionData(KEY_WORLD_TYPE);
            Boolean structures = (Boolean) context.getSessionData(KEY_GENERATE_STRUCTURES);
            String seed = (String) context.getSessionData(KEY_SEED);
            
            // Schedule creation on main thread
            scheduler.global().runLater(Duration.ofMillis(50), () -> {
                try {
                    var creation = worldService.createWorld(worldName, env, type, structures, seed);
                    if (creation != null) {
                        Arg world = Arg.string("world", worldName);
                        String refusal = context.getForWhom() instanceof Player player
                                ? sendToSpawn(player, creation.world()) : null;
                        send(context, creation.openedExisting() ? "wizard.opened_existing"
                                : refusal == null ? "wizard.success" : "world.create.success", world);
                        if (refusal != null) {
                            send(context, refusal, world);
                        }
                    } else {
                        send(context, "wizard.failed", Arg.string("world", worldName));
                    }
                } catch (RuntimeException e) {
                    worldService.logCreationError(worldName, e);
                    send(context, "wizard.error");
                }
            });
            
            return Prompt.END_OF_CONVERSATION;
        }

        /** @return the key of the message that says why the player did not arrive, or {@code null} */
        private String sendToSpawn(Player player, World world) {
            Location arrival = worldService.arrivalAtSpawn(player, world);
            if (arrival == null) {
                return "error.no_safe_place";
            }
            return player.teleport(arrival) ? null : "error.teleport_failed";
        }
    }
    
    private Text getEnvironmentName(World.Environment env) {
        switch (env) {
            case NORMAL: return text("environment.normal");
            case NETHER: return text("environment.nether");
            case THE_END: return text("environment.the_end");
            default: return Text.plain(env.name());
        }
    }
    
    private Text getTypeName(WorldType type) {
        switch (type) {
            case NORMAL: return text("type.normal");
            case FLAT: return text("type.flat");
            case AMPLIFIED: return text("type.amplified");
            case LARGE_BIOMES: return text("type.large_biomes");
            default: return Text.plain(type.name());
        }
    }
    
    private Text text(String key, Arg... args) {
        return Text.of(messages.key("worlds." + key), args);
    }

    private String prompt(ConversationContext context, String key, Arg... args) {
        Audience viewer = context.getForWhom() instanceof Audience audience ? audience : Audience.empty();
        return LegacyComponentSerializer.legacySection().serialize(messages.render(text(key, args), viewer));
    }

    private void send(ConversationContext context, String key, Arg... args) {
        if (context.getForWhom() instanceof Audience audience) {
            messages.send(audience, text(key, args));
        } else {
            context.getForWhom().sendRawMessage(prompt(context, key, args));
        }
    }
}
