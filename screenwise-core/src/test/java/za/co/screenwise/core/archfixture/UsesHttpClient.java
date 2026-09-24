package za.co.screenwise.core.archfixture;

import java.net.http.HttpClient;

/** Breaks the pure-Java rule on purpose. */
public final class UsesHttpClient {

    private UsesHttpClient() {}

    public static HttpClient.Version version(HttpClient client) {
        return client.version();
    }
}
