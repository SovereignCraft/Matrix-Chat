package com.sovereigncraft.MatrixChat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MatrixBot {

    private final MatrixChat plugin;
    private final String homeserverUrl;
    private final String username;
    private final String password;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final Gson gson = new Gson();
    private String accessToken;
    private String since;
    private final List<MatrixListener> listeners = new ArrayList<>();
    
    // Executor for the long-polling sync loop (needs its own thread)
    private final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();
    // Executor for other async tasks (avatar uploads, etc.)
    private final ExecutorService taskExecutor = Executors.newCachedThreadPool();
    
    // Cache for user access tokens: UserId -> AccessToken
    private final Map<String, String> userTokenCache = new ConcurrentHashMap<>();

    public MatrixBot(MatrixChat plugin, String homeserverUrl, String username, String password) {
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
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/join/" + roomId))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build();

            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            plugin.getLogger().warning("Failed to join room " + roomId + ". Please ensure the bot is invited. Error: " + response.body());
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

        String taggedMessage = "[MC] " + message;
        String userToken = userTokenCache.computeIfAbsent(userId, this::fetchUserAccessToken);

        if (userToken != null) {
            sendMessageInternal(roomId, taggedMessage, userToken);
        } else {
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

    public CompletableFuture<Boolean> createAccount(String username) {
        if (accessToken == null) {
            plugin.getLogger().warning("Not logged in to Matrix, cannot create user.");
            return CompletableFuture.completedFuture(false);
        }

        String domain = this.username.substring(this.username.indexOf(":") + 1);
        String fullUserId = "@" + username + ":" + domain;

        JsonObject registerBody = new JsonObject();
        registerBody.addProperty("displayname", username);
        registerBody.addProperty("admin", false);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_synapse/admin/v2/users/" + fullUserId))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(registerBody)))
                    .build();

            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> {
                        if (response.statusCode() == 200 || response.statusCode() == 201) {
                            plugin.getLogger().info("Successfully created user: " + fullUserId);
                            return true;
                        } else {
                            plugin.getLogger().warning("Failed to create user " + fullUserId + ": " + response.body());
                            return false;
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error creating Matrix user: " + e.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    public CompletableFuture<Boolean> updatePassword(String userId, String password) {
        JsonObject passwordBody = new JsonObject();
        passwordBody.addProperty("new_password", password);
        passwordBody.addProperty("logout_devices", false);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_synapse/admin/v1/reset_password/" + userId))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(passwordBody)))
                    .build();

            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> {
                        if (response.statusCode() == 200) {
                            plugin.getLogger().info("Successfully set password for: " + userId);
                            return true;
                        } else {
                            plugin.getLogger().warning("Failed to set password for " + userId + ": " + response.body());
                            return false;
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error setting password: " + e.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    public CompletableFuture<Boolean> setDisplayName(String userId, String newDisplayName) {
        if (accessToken == null) return CompletableFuture.completedFuture(false);

        JsonObject body = new JsonObject();
        body.addProperty("displayname", newDisplayName);

        try {
            String userToken = userTokenCache.computeIfAbsent(userId, this::fetchUserAccessToken);
            if (userToken == null) {
                 plugin.getLogger().warning("Could not get access token for " + userId + " to set display name.");
                 return CompletableFuture.completedFuture(false);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/profile/" + userId + "/displayname"))
                    .header("Authorization", "Bearer " + userToken)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                    .build();

            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> {
                        if (response.statusCode() == 200) {
                            plugin.getLogger().info("Successfully updated display name for " + userId);
                            return true;
                        } else {
                            plugin.getLogger().warning("Failed to update display name for " + userId + ": " + response.body());
                            return false;
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error setting display name: " + e.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    public CompletableFuture<Boolean> doesUserExist(String userId) {
        if (accessToken == null) return CompletableFuture.completedFuture(false);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_synapse/admin/v2/users/" + userId))
                    .header("Authorization", "Bearer " + accessToken)
                    .GET()
                    .build();

            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> response.statusCode() == 200);
        } catch (Exception e) {
            plugin.getLogger().severe("Error checking user existence: " + e.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    public CompletableFuture<Boolean> setAvatarFromExternalUrl(String userId, String externalUrl) {
        return setAvatarFromExternalUrl(userId, externalUrl, false);
    }

    public CompletableFuture<Boolean> setAvatarFromExternalUrl(String userId, String externalUrl, boolean checkHash) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // 1. Download image with User-Agent
                HttpRequest downloadReq = HttpRequest.newBuilder()
                        .uri(URI.create(externalUrl))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                        .GET()
                        .build();
                HttpResponse<byte[]> downloadRes = httpClient.send(downloadReq, HttpResponse.BodyHandlers.ofByteArray());
                
                if (downloadRes.statusCode() != 200) {
                    plugin.getLogger().warning("Failed to download avatar from " + externalUrl + ". Status: " + downloadRes.statusCode());
                    return null;
                }
                byte[] imageBytes = downloadRes.body();
                
                if (checkHash) {
                    MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    byte[] hashBytes = digest.digest(imageBytes);
                    String hash = Base64.getEncoder().encodeToString(hashBytes);
                    
                    String storedHash = plugin.getAvatarsConfig().getString(userId);
                    if (hash.equals(storedHash)) {
                        // Avatar hasn't changed
                        return "UNCHANGED";
                    }
                    
                    // Update stored hash
                    plugin.getAvatarsConfig().set(userId, hash);
                    plugin.saveAvatarsConfig();
                }

                plugin.getLogger().info("Uploading avatar to Matrix...");

                // 2. Upload to Matrix
                HttpRequest uploadReq = HttpRequest.newBuilder()
                        .uri(URI.create(homeserverUrl + "/_matrix/media/r0/upload"))
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Content-Type", "image/png")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(imageBytes))
                        .build();
                
                HttpResponse<String> uploadRes = httpClient.send(uploadReq, HttpResponse.BodyHandlers.ofString());
                if (uploadRes.statusCode() != 200) {
                    plugin.getLogger().warning("Failed to upload avatar to Matrix: " + uploadRes.body());
                    return null;
                }
                
                JsonObject uploadJson = gson.fromJson(uploadRes.body(), JsonObject.class);
                String mxcUrl = uploadJson.get("content_uri").getAsString();
                plugin.getLogger().info("Avatar uploaded successfully. MXC URL: " + mxcUrl);
                return mxcUrl;
            } catch (Exception e) {
                plugin.getLogger().severe("Error processing avatar: " + e.getMessage());
                e.printStackTrace();
                return null;
            }
        }, taskExecutor).thenCompose(mxcUrl -> {
            if (mxcUrl == null) {
                return CompletableFuture.completedFuture(false);
            }
            if (mxcUrl.equals("UNCHANGED")) {
                return CompletableFuture.completedFuture(true);
            }
            return setAvatarUrl(userId, mxcUrl);
        });
    }

    public CompletableFuture<Boolean> setAvatarUrl(String userId, String mxcUrl) {
        if (accessToken == null) {
            return CompletableFuture.completedFuture(false);
        }
        JsonObject avatarBody = new JsonObject();
        avatarBody.addProperty("avatar_url", mxcUrl);

        try {
            String userToken = userTokenCache.computeIfAbsent(userId, this::fetchUserAccessToken);
            if (userToken == null) {
                 plugin.getLogger().warning("Could not get access token for " + userId + " to set avatar.");
                 return CompletableFuture.completedFuture(false);
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/profile/" + userId + "/avatar_url"))
                    .header("Authorization", "Bearer " + userToken) // Use USER token, not admin token
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(avatarBody)))
                    .build();
            
            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> {
                        if (response.statusCode() == 200) {
                            plugin.getLogger().info("Successfully set avatar for " + userId);
                            return true;
                        } else {
                            plugin.getLogger().warning("Failed to set avatar for " + userId + ": " + response.body());
                            return false;
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error setting Matrix avatar: " + e.getMessage());
            return CompletableFuture.completedFuture(false);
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

    public CompletableFuture<Boolean> forceJoinUser(String roomId, String userId) {
        if (accessToken == null) {
            return CompletableFuture.completedFuture(false);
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
            
            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenApply(response -> {
                        if (response.statusCode() != 200) {
                            plugin.getLogger().warning("Failed to force join user " + userId + " to room " + roomId + ": " + response.body());
                            return false;
                        } else {
                            plugin.getLogger().info("Successfully force joined user " + userId + " to room " + roomId);
                            return true;
                        }
                    });
        } catch (Exception e) {
            plugin.getLogger().severe("Error force joining user to room: " + e.getMessage());
            return CompletableFuture.completedFuture(false);
        }
    }

    private void startSync() {
        syncExecutor.submit(() -> {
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
        syncExecutor.shutdownNow();
        taskExecutor.shutdownNow();
    }
}
