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
                startSync();
            } else {
                plugin.getLogger().severe("Failed to log in to Matrix homeserver: " + response.body());
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Error during Matrix login: " + e.getMessage());
        }
    }

    public void sendMessage(String roomId, String message) {
        if (accessToken == null) {
            plugin.getLogger().warning("Not logged in to Matrix, cannot send message.");
            return;
        }
        JsonObject messageBody = new JsonObject();
        messageBody.addProperty("msgtype", "m.text");
        messageBody.addProperty("body", message);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/rooms/" + roomId + "/send/m.room.message/" + System.currentTimeMillis()))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(gson.toJson(messageBody)))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            plugin.getLogger().severe("Error sending Matrix message: " + e.getMessage());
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
