package com.sovereigncraft.MatrixChat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MatrixBot {

    private final JavaPlugin plugin;
    private final String homeserverUrl;
    private final String username;
    private final String password;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final Gson gson = new Gson();
    private String accessToken;
    private String since;
    private final List<MatrixListener> listeners = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    
    // Cache for user access tokens: UserId -> AccessToken
    private final Map<String, String> userTokenCache = new ConcurrentHashMap<>();

    public MatrixBot(JavaPlugin plugin, String homeserverUrl, String username, String password) {
        this.plugin = plugin;
        this.homeserverUrl = homeserverUrl;
        this.username = username;
        this.password = password;
    }

    public void login() {
        JsonObject loginBody = new JsonObject();
        loginBody.addProperty("type", "m.login.password");
        JsonObject identifier = new JsonObject();
        identifier.addProperty("type", "m.id.user");
        identifier.addProperty("user", username);
        loginBody.add("identifier", identifier);
        loginBody.addProperty("password", password);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/login"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(loginBody)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonObject responseBody = gson.fromJson(response.body(), JsonObject.class);
                this.accessToken = responseBody.get("access_token").getAsString();
                plugin.getLogger().info("Successfully logged in to Matrix homeserver.");
                
                // Perform initial sync to get the latest token without processing events
                initialSync();
                
                startSync();
            } else {
                plugin.getLogger().severe("Failed to log in to Matrix homeserver: " + response.body());
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Error during Matrix login: " + e.getMessage());
        }
    }

    private void initialSync() {
        try {
            // Sync with timeout=0 to get the latest token immediately
            String syncUrl = homeserverUrl + "/_matrix/client/r0/sync?timeout=0";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(syncUrl))
                    .header("Authorization", "Bearer " + accessToken)
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonObject responseBody = gson.fromJson(response.body(), JsonObject.class);
                this.since = responseBody.get("next_batch").getAsString();
                plugin.getLogger().info("Initial sync complete. Listening for new messages.");
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Error during initial sync: " + e.getMessage());
        }
    }

    public void joinRoom(String roomId) {
        if (accessToken == null) return;

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/rooms/" + roomId + "/join"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build();

            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            plugin.getLogger().warning("Failed to join room " + roomId + ": " + response.body());
                        } else {
                            plugin.getLogger().info("Successfully joined room: " + roomId);
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error joining room: " + e.getMessage());
        }
    }

    public void sendMessage(String roomId, String message) {
        sendMessageInternal(roomId, message, this.accessToken);
    }

    public void sendMessageAsUser(String roomId, String userId, String message, String fallbackPrefix) {
        if (accessToken == null) {
            plugin.getLogger().warning("Bot not logged in, cannot send message.");
            return;
        }

        // Prepend [MC] to the message
        String taggedMessage = "[MC] " + message;

        // Try to get cached token or fetch a new one
        String userToken = userTokenCache.computeIfAbsent(userId, this::fetchUserAccessToken);

        if (userToken != null) {
            // We have a token, try to send as user
            sendMessageInternal(roomId, taggedMessage, userToken);
        } else {
            // Could not get token (user likely doesn't exist), fall back to bot
            sendMessageInternal(roomId, fallbackPrefix + taggedMessage, this.accessToken);
        }
    }

    private String fetchUserAccessToken(String userId) {
        try {
            JsonObject loginBody = new JsonObject();
            loginBody.addProperty("type", "m.login.application_service");
            JsonObject identifier = new JsonObject();
            identifier.addProperty("type", "m.id.user");
            identifier.addProperty("user", userId);
            loginBody.add("identifier", identifier);

            // Use the Admin API to login as the user
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_synapse/admin/v1/users/" + userId + "/login"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonObject responseBody = gson.fromJson(response.body(), JsonObject.class);
                return responseBody.get("access_token").getAsString();
            } else {
                // User probably doesn't exist or other error
                return null;
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Error fetching access token for user " + userId + ": " + e.getMessage());
            return null;
        }
    }

    private void sendMessageInternal(String roomId, String message, String token) {
        JsonObject messageBody = new JsonObject();
        messageBody.addProperty("msgtype", "m.text");
        messageBody.addProperty("body", message);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/rooms/" + roomId + "/send/m.room.message/" + System.currentTimeMillis()))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(messageBody)))
                    .build();
            
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            // If it fails with the user token (e.g. expired), we might want to clear cache, but for now just log
                            plugin.getLogger().warning("Failed to send message to " + roomId + ": " + response.body());
                            if (token.equals(userTokenCache.get(userTokenCache.keySet().stream().filter(k -> userTokenCache.get(k).equals(token)).findFirst().orElse(null)))) {
                                userTokenCache.values().remove(token);
                            }
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error sending Matrix message: " + e.getMessage());
        }
    }

    public void registerUser(String username, String password) {
        if (accessToken == null) {
            plugin.getLogger().warning("Not logged in to Matrix, cannot register user.");
            return;
        }
        JsonObject registerBody = new JsonObject();
        registerBody.addProperty("username", username);
        registerBody.addProperty("password", password);
        JsonObject auth = new JsonObject();
        auth.addProperty("type", "m.login.dummy");
        registerBody.add("auth", auth);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_synapse/admin/v1/register"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(registerBody)))
                    .build();
            
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() == 200) {
                            plugin.getLogger().info("Successfully registered user: " + username);
                        } else {
                            plugin.getLogger().warning("Failed to register user " + username + ": " + response.body());
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error registering Matrix user: " + e.getMessage());
        }
    }

    public void setAvatarUrl(String userId, String avatarUrl) {
        if (accessToken == null) {
            plugin.getLogger().warning("Not logged in to Matrix, cannot set avatar.");
            return;
        }
        JsonObject avatarBody = new JsonObject();
        avatarBody.addProperty("avatar_url", avatarUrl);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/profile/" + userId + "/avatar_url"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(avatarBody)))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            plugin.getLogger().severe("Error setting Matrix avatar: " + e.getMessage());
        }
    }

    public void inviteUser(String roomId, String userId) {
        if (accessToken == null) {
            return;
        }
        JsonObject inviteBody = new JsonObject();
        inviteBody.addProperty("user_id", userId);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/rooms/" + roomId + "/invite"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(inviteBody)))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            plugin.getLogger().severe("Error inviting user to room: " + e.getMessage());
        }
    }

    public void forceJoinUser(String roomId, String userId) {
        if (accessToken == null) {
            return;
        }
        JsonObject joinBody = new JsonObject();
        joinBody.addProperty("user_id", userId);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_synapse/admin/v1/join/" + roomId))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(joinBody)))
                    .build();
            
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            plugin.getLogger().warning("Failed to force join user " + userId + " to room " + roomId + ": " + response.body());
                        } else {
                            plugin.getLogger().info("Successfully force joined user " + userId + " to room " + roomId);
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error force joining user to room: " + e.getMessage());
        }
    }

    private void startSync() {
        executor.submit(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    String syncUrl = homeserverUrl + "/_matrix/client/r0/sync?timeout=30000";
                    if (since != null) {
                        syncUrl += "&since=" + since;
                    }
                    HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create(syncUrl))
                            .header("Authorization", "Bearer " + accessToken)
                            .build();
                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() == 200) {
                        JsonObject responseBody = gson.fromJson(response.body(), JsonObject.class);
                        since = responseBody.get("next_batch").getAsString();
                        if (responseBody.has("rooms")) {
                            JsonObject rooms = responseBody.getAsJsonObject("rooms");
                            if (rooms.has("join")) {
                                rooms.getAsJsonObject("join").entrySet().forEach(entry -> {
                                    String roomId = entry.getKey();
                                    JsonObject roomData = entry.getValue().getAsJsonObject();
                                    if (roomData.has("timeline")) {
                                        roomData.getAsJsonObject("timeline").getAsJsonArray("events").forEach(eventElement -> {
                                            JsonObject event = eventElement.getAsJsonObject();
                                            if (event.get("type").getAsString().equals("m.room.message")) {
                                                JsonObject content = event.getAsJsonObject("content");
                                                if (content.get("msgtype").getAsString().equals("m.text")) {
                                                    String sender = event.get("sender").getAsString();
                                                    String body = content.get("body").getAsString();
                                                    for (MatrixListener listener : listeners) {
                                                        Bukkit.getScheduler().runTask(plugin, () -> listener.onMessageReceived(roomId, sender, body));
                                                    }
                                                }
                                            }
                                        });
                                    }
                                });
                            }
                        }
                    }
                } catch (Exception e) {
                    plugin.getLogger().severe("Error during Matrix sync: " + e.getMessage());
                }
            }
        });
    }
    
    public void addListener(MatrixListener listener) {
        listeners.add(listener);
    }

    public void logout() {
        executor.shutdownNow();
    }
}
