public class Main {
    public static void main(String[] args) {
        try {
            new WebServer(ServerConfig.parse(args)).run();
        } catch (Exception e) {
            System.err.println("wserver: " + e);
            System.exit(1);
        }
    }
}
