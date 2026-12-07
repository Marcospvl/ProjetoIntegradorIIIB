import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

public class App {
    static final int PORT = 8080;
    static final Path DATA_DIR = Paths.get("data");
    static final Path PUBLIC_DIR = Paths.get("public");

    static final List<Map<String, String>> users = Collections.synchronizedList(new ArrayList<>());
    static final List<Map<String, String>> projects = Collections.synchronizedList(new ArrayList<>());
    static final List<Map<String, String>> tasks = Collections.synchronizedList(new ArrayList<>());
    static final Map<String, String> tokens = new ConcurrentHashMap<>();

    public static void main(String[] args) throws Exception {
        Files.createDirectories(DATA_DIR);
        loadAll();

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/api/", App::handleApi);
        server.createContext("/", App::handleStatic);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("==============================================");
        System.out.println(" Sistema Gerenciador de Tarefas - Java");
        System.out.println("==============================================");
        System.out.println(" URL:    http://localhost:" + PORT);
        System.out.println(" Dados:  " + DATA_DIR.toAbsolutePath());
        System.out.println(" Static: " + PUBLIC_DIR.toAbsolutePath());
        System.out.println(" Ctrl+C para encerrar.");
        System.out.println("==============================================");
    }

    // ============ API ============
    static void handleApi(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, PATCH, DELETE, OPTIONS");
        ex.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type, X-Token");
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) { ex.sendResponseHeaders(204, -1); ex.close(); return; }

        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        try {
            if (path.equals("/api/register") && method.equals("POST")) { handleRegister(ex, body); return; }
            if (path.equals("/api/login") && method.equals("POST")) { handleLogin(ex, body); return; }
            if (path.equals("/api/users") && method.equals("GET")) { handleUsers(ex); return; }
            if (path.equals("/api/projects") && method.equals("GET")) { handleGetProjects(ex); return; }
            if (path.equals("/api/projects") && method.equals("POST")) { handleCreateProject(ex, body); return; }
            if (path.matches("/api/projects/[^/]+") && method.equals("DELETE")) { handleDeleteProject(ex, path.substring(14)); return; }
            if (path.matches("/api/projects/[^/]+/tasks") && method.equals("GET")) { handleGetTasks(ex, path.replaceAll("/api/projects/([^/]+)/tasks", "$1")); return; }
            if (path.equals("/api/tasks") && method.equals("POST")) { handleCreateTask(ex, body); return; }
            if (path.matches("/api/tasks/[^/]+") && method.equals("PATCH")) { handleUpdateTask(ex, path.substring(11), body); return; }
            if (path.matches("/api/tasks/[^/]+") && method.equals("DELETE")) { handleDeleteTask(ex, path.substring(11)); return; }
            sendJson(ex, 404, "{\"error\":\"not found\"}");
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(ex, 500, "{\"error\":\"" + esc(e.getMessage()) + "\"}");
        }
    }

    static String auth(HttpExchange ex) {
        String t = ex.getRequestHeaders().getFirst("X-Token");
        return t == null ? null : tokens.get(t);
    }

    static void handleRegister(HttpExchange ex, String body) throws IOException {
        Map<String, String> r = parseJson(body);
        String name = r.get("name"), email = r.get("email"), pass = r.get("password");
        if (name == null || email == null || pass == null) { sendJson(ex, 400, "{\"error\":\"Dados incompletos\"}"); return; }
        synchronized (users) {
            for (Map<String, String> u : users) if (email.equals(u.get("email"))) { sendJson(ex, 400, "{\"error\":\"E-mail já cadastrado\"}"); return; }
            Map<String, String> u = new HashMap<>();
            u.put("id", UUID.randomUUID().toString()); u.put("name", name); u.put("email", email); u.put("password", pass);
            users.add(u); saveUsers();
            sendJson(ex, 200, "{\"ok\":true}");
        }
    }

    static void handleLogin(HttpExchange ex, String body) throws IOException {
        Map<String, String> r = parseJson(body);
        String email = r.get("email"), pass = r.get("password");
        synchronized (users) {
            for (Map<String, String> u : users) {
                if (email.equals(u.get("email")) && pass.equals(u.get("password"))) {
                    String token = UUID.randomUUID().toString();
                    tokens.put(token, u.get("id"));
                    sendJson(ex, 200, "{\"token\":\"" + token + "\",\"userId\":\"" + u.get("id") + "\",\"name\":\"" + esc(u.get("name")) + "\"}");
                    return;
                }
            }
        }
        sendJson(ex, 401, "{\"error\":\"E-mail ou senha inválidos\"}");
    }

    static void handleUsers(HttpExchange ex) throws IOException {
        if (auth(ex) == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        synchronized (users) {
            for (Map<String, String> u : users) {
                if (!first) sb.append(","); first = false;
                sb.append("{\"id\":\"").append(u.get("id")).append("\",\"name\":\"").append(esc(u.get("name"))).append("\",\"email\":\"").append(esc(u.get("email"))).append("\"}");
            }
        }
        sendJson(ex, 200, sb.append("]").toString());
    }

    static void handleGetProjects(HttpExchange ex) throws IOException {
        String uid = auth(ex);
        if (uid == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        synchronized (projects) {
            for (Map<String, String> p : projects) {
                String m = p.get("members");
                if (m != null && Arrays.asList(m.split(",")).contains(uid)) {
                    if (!first) sb.append(","); first = false;
                    sb.append("{\"id\":\"").append(p.get("id")).append("\",\"name\":\"").append(esc(p.get("name"))).append("\",\"description\":\"").append(esc(p.getOrDefault("description", ""))).append("\",\"deadline\":\"").append(p.getOrDefault("deadline", "")).append("\",\"ownerId\":\"").append(p.get("ownerId")).append("\",\"members\":\"").append(p.get("members")).append("\"}");
                }
            }
        }
        sendJson(ex, 200, sb.append("]").toString());
    }

    static void handleCreateProject(HttpExchange ex, String body) throws IOException {
        String uid = auth(ex);
        if (uid == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        Map<String, String> r = parseJson(body);
        String id = UUID.randomUUID().toString();
        Map<String, String> p = new HashMap<>();
        p.put("id", id); p.put("name", r.getOrDefault("name", ""));
        p.put("description", r.getOrDefault("description", ""));
        p.put("deadline", r.getOrDefault("deadline", ""));
        p.put("ownerId", uid);
        String members = r.getOrDefault("members", "");
        if (!members.contains(uid)) members = members.isEmpty() ? uid : uid + "," + members;
        p.put("members", members);
        synchronized (projects) { projects.add(p); saveProjects(); }
        sendJson(ex, 200, "{\"id\":\"" + id + "\"}");
    }

    static void handleDeleteProject(HttpExchange ex, String id) throws IOException {
        if (auth(ex) == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        synchronized (projects) { projects.removeIf(p -> id.equals(p.get("id"))); saveProjects(); }
        synchronized (tasks) { tasks.removeIf(t -> id.equals(t.get("projectId"))); saveTasks(); }
        sendJson(ex, 200, "{\"ok\":true}");
    }

    static void handleGetTasks(HttpExchange ex, String projectId) throws IOException {
        if (auth(ex) == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        synchronized (tasks) {
            for (Map<String, String> t : tasks) {
                if (projectId.equals(t.get("projectId"))) {
                    if (!first) sb.append(","); first = false;
                    sb.append("{\"id\":\"").append(t.get("id")).append("\",\"title\":\"").append(esc(t.get("title"))).append("\",\"description\":\"").append(esc(t.getOrDefault("description", ""))).append("\",\"assigneeId\":\"").append(t.getOrDefault("assigneeId", "")).append("\",\"deadline\":\"").append(t.getOrDefault("deadline", "")).append("\",\"status\":\"").append(t.getOrDefault("status", "todo")).append("\"}");
                }
            }
        }
        sendJson(ex, 200, sb.append("]").toString());
    }

    static void handleCreateTask(HttpExchange ex, String body) throws IOException {
        if (auth(ex) == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        Map<String, String> r = parseJson(body);
        String id = UUID.randomUUID().toString();
        Map<String, String> t = new HashMap<>();
        t.put("id", id); t.put("projectId", r.getOrDefault("projectId", ""));
        t.put("title", r.getOrDefault("title", ""));
        t.put("description", r.getOrDefault("description", ""));
        t.put("assigneeId", r.getOrDefault("assigneeId", ""));
        t.put("deadline", r.getOrDefault("deadline", ""));
        t.put("status", "todo");
        synchronized (tasks) { tasks.add(t); saveTasks(); }
        sendJson(ex, 200, "{\"id\":\"" + id + "\"}");
    }

    static void handleUpdateTask(HttpExchange ex, String id, String body) throws IOException {
        if (auth(ex) == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        Map<String, String> r = parseJson(body);
        synchronized (tasks) {
            for (Map<String, String> t : tasks) {
                if (id.equals(t.get("id"))) {
                    if (r.containsKey("status")) t.put("status", r.get("status"));
                    saveTasks();
                    sendJson(ex, 200, "{\"ok\":true}");
                    return;
                }
            }
        }
        sendJson(ex, 404, "{\"error\":\"Tarefa não encontrada\"}");
    }

    static void handleDeleteTask(HttpExchange ex, String id) throws IOException {
        if (auth(ex) == null) { sendJson(ex, 401, "{\"error\":\"Não autorizado\"}"); return; }
        synchronized (tasks) { tasks.removeIf(t -> id.equals(t.get("id"))); saveTasks(); }
        sendJson(ex, 200, "{\"ok\":true}");
    }

    // ============ STATIC ============
    static void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        Path file = PUBLIC_DIR.resolve(path.substring(1)).normalize();
        if (!file.startsWith(PUBLIC_DIR) || !Files.exists(file) || Files.isDirectory(file)) {
            file = PUBLIC_DIR.resolve("index.html");
        }
        if (!Files.exists(file)) { sendText(ex, 404, "Crie public/index.html"); return; }
        byte[] b = Files.readAllBytes(file);
        ex.getResponseHeaders().add("Content-Type", mime(file.toString()));
        ex.sendResponseHeaders(200, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    static String mime(String p) {
        if (p.endsWith(".html")) return "text/html; charset=utf-8";
        if (p.endsWith(".css")) return "text/css; charset=utf-8";
        if (p.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (p.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }

    static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    static void sendText(HttpExchange ex, int code, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    // ============ UTILS ============
    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }

    static Map<String, String> parseJson(String body) {
        Map<String, String> m = new HashMap<>();
        if (body == null || body.isEmpty()) return m;
        Pattern p = Pattern.compile("\"([^\"]+)\"\\s*:\\s*(\"((?:[^\"\\\\]|\\\\.)*)\"|([^,}]+))");
        Matcher mt = p.matcher(body);
        while (mt.find()) {
            String key = mt.group(1);
            String val;
            if (mt.group(3) != null) {
                val = mt.group(3).replace("\\\"", "\"").replace("\\\\", "\\").replace("\\n", "\n").replace("\\r", "\r");
            } else {
                val = mt.group(4).trim();
                if ("null".equals(val)) val = null;
            }
            m.put(key, val);
        }
        return m;
    }

    // ============ PERSISTENCE ============
    static void loadAll() {
        users.addAll(loadFile("users.txt", List.of("id", "name", "email", "password")));
        projects.addAll(loadFile("projects.txt", List.of("id", "name", "description", "deadline", "ownerId", "members")));
        tasks.addAll(loadFile("tasks.txt", List.of("id", "projectId", "title", "description", "assigneeId", "deadline", "status")));
    }

    static List<Map<String, String>> loadFile(String name, List<String> fields) {
        List<Map<String, String>> list = new ArrayList<>();
        Path p = DATA_DIR.resolve(name);
        if (!Files.exists(p)) return list;
        try {
            for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                if (line.isEmpty()) continue;
                String[] parts = line.split("\\|", -1);
                Map<String, String> m = new HashMap<>();
                for (int i = 0; i < fields.size(); i++) m.put(fields.get(i), i < parts.length ? parts[i] : "");
                list.add(m);
            }
        } catch (Exception e) { System.err.println("Erro ao carregar " + name + ": " + e.getMessage()); }
        return list;
    }

    static void saveUsers() { saveFile("users.txt", users, List.of("id", "name", "email", "password")); }
    static void saveProjects() { saveFile("projects.txt", projects, List.of("id", "name", "description", "deadline", "ownerId", "members")); }
    static void saveTasks() { saveFile("tasks.txt", tasks, List.of("id", "projectId", "title", "description", "assigneeId", "deadline", "status")); }

    static void saveFile(String name, List<Map<String, String>> list, List<String> fields) {
        try {
            StringBuilder sb = new StringBuilder();
            synchronized (list) {
                for (Map<String, String> m : list) {
                    List<String> vals = new ArrayList<>();
                    for (String f : fields) {
                        String v = m.getOrDefault(f, "");
                        vals.add(v.replace("\n", " ").replace("|", " "));
                    }
                    sb.append(String.join("|", vals)).append("\n");
                }
            }
            Files.write(DATA_DIR.resolve(name), sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { System.err.println("Erro ao salvar " + name + ": " + e.getMessage()); }
    }
}
