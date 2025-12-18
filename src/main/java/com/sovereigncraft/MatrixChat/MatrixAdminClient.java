package com.sovereigncraft.MatrixChat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public class MatrixAdminClient {

    private final JavaPlugin plugin;
    private final String homeserverUrl;
    private final String adminUsername;
    private final String adminPassword;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final Gson gson = new Gson();
    private String accessToken;

    public MatrixAdminClient(JavaPlugin plugin, String homeserverUrl, String adminUsername, String adminPassword) {
        this.plugin = plugin;
        this.homeserverUrl = homeserverUrl;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    public void login() {
        JsonObject loginBody = new JsonObject();
        loginBody.addProperty("type", "m.login.password");
        JsonObject identifier = new JsonObject();
        identifier.addProperty("type", "m.id.user");
        identifier.addProperty("user", adminUsername);
        loginBody.add("identifier", identifier);
        loginBody.addProperty("password", adminPassword);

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
                plugin.getLogger().info("Successfully logged in to Matrix homeserver as admin.");
            } else {
                plugin.getLogger().severe("Failed to log in to Matrix homeserver as admin: " + response.body());
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Error during Matrix admin login: " + e.getMessage());
        }
    }

    public void registerUser(String username, String password) {
        if (accessToken == null) {
            plugin.getLogger().warning("Not logged in to Matrix as admin, cannot register user.");
            return;
        }
        JsonObject registerBody = new JsonObject();
        registerBody.addProperty("username", username);
        registerBody.addProperty("password", password);
        registerBody.addProperty("auth", "{\"type\":\"m.login.dummy\"}");

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(homeserverUrl + "/_matrix/client/r0/register?kind=user"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(registerBody)))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            plugin.getLogger().severe("Error registering Matrix user: " + e.getMessage());
        }
    }

    public void setAvatarUrl(String userId, String avatarUrl) {
        if (accessToken == null) {
            plugin.getLogger().warning("Not logged in to Matrix as admin, cannot set avatar.");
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
}
