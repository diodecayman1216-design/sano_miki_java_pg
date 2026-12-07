import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer; // Webページの要求を受け取って返事をする仕組みを使います。
import java.io.IOException; // ファイルの読み書きで起きた問題を扱います。
import java.net.InetSocketAddress; // 待ち受けに使う番号を指定するために使います。
import java.net.URLDecoder; // URL用に変換された文字を元に戻すために使います。
import java.nio.charset.StandardCharsets; // 文字の読み取り方に UTF-8 を指定するために使います。
import java.nio.file.Files; // ファイルを読み書きします。
import java.nio.file.NoSuchFileException; // 保存ファイルが存在しない場合を見分けます。
import java.nio.file.Path; // 保存先のパスを指定します。
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList; // 項目を追加できる一覧を作るために使います。
import java.util.Collections;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List; // 項目を順番に並べる一覧を扱うために使います。

public class App {
    private static final String DATABASE_URL = "jdbc:sqlite:todos.db";
    private static final Path CSV_FILE = Path.of("todos.csv");

    public static void main(String[] args) throws Exception {
        initializeDatabase();
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", App::handleRequest);
        server.createContext("/api/todos", App::handleTodosApi); // main の server.start() の前で、一覧 API を登録します。
        server.start();
        System.out.println("サーバー起動: http://localhost:8080 （止めるときは Ctrl+C）");
    }

    private static void handleTodosApi(HttpExchange exchange) throws IOException { // Todo 一覧のリクエストを処理します。
        try (exchange) { // 処理が終わったら通信を閉じます。
            if (!"/api/todos".equals(exchange.getRequestURI().getPath())) { // 同じ接頭辞で始まる別のパスを判定します。
                exchange.sendResponseHeaders(404, -1); // 一覧 API のパスと一致しない場合は 404 を返します。
                return; // ここで処理を終えます。
            } // パスの確認を終えます。
            if (!"GET".equals(exchange.getRequestMethod())) { // GET 以外のメソッドを判定します。
                exchange.getResponseHeaders().set("Allow", "GET"); // 利用できるメソッドを伝えます。
                exchange.sendResponseHeaders(405, -1); // GET 以外には 405 を返します。
                return; // ここで処理を終えます。
            } // メソッドの確認を終えます。
            List<Todo> todos; // データベースから読み込んだ一覧を保持します。
            try { // 一覧の読み込みに失敗した場合に備えます。
                todos = readTodos(); // 画面と同じ処理で全 Todo を読み込みます。
            } catch (SQLException e) { // データベースのエラーを処理します。
                System.err.println("Todo の読み込みに失敗しました: " + e.getMessage()); // サーバーのログに詳細を残します。
                exchange.sendResponseHeaders(500, -1); // 読み込みに失敗したら 500 を返します。
                return; // ここで処理を終えます。
            } // 読み込み時のエラー処理を終えます。
            java.util.StringJoiner json = new java.util.StringJoiner(",", "[", "]"); // 要素をカンマで区切り、0 件なら空配列にします。
            for (Todo todo : todos) { // Todo を一覧の順に処理します。
                json.add("{\"title\":\"" + escapeJson(todo.getTitle()) + "\",\"done\":" + todo.isDone() + "}"); // タイトルと真偽値を
                                                                                                                // JSON
                                                                                                                // に追加します。
            } // 全 Todo の追加を終えます。
            byte[] body = json.toString().getBytes(StandardCharsets.UTF_8); // JSON を UTF-8 のバイト列に変換します。
            exchange.getResponseHeaders().set("Content-Type", "application/json"); // JSON のメディアタイプを指定します。
            exchange.sendResponseHeaders(200, body.length); // 成功のステータスと本文のバイト数を送ります。
            exchange.getResponseBody().write(body); // JSON の本文を送ります。
        } // 通信を閉じます。
    } // 一覧 API の処理を終えます。

    private static String escapeJson(String value) { // JSON の文字列に埋め込める形に変換します。
        StringBuilder escaped = new StringBuilder(); // 変換後の文字を順にためます。
        for (int i = 0; i < value.length(); i++) { // タイトルの文字を順に調べます。
            char c = value.charAt(i); // 現在の文字を取り出します。
            switch (c) { // JSON で特別な扱いが必要な文字を判定します。
                case '"' -> escaped.append("\\\""); // 二重引用符をエスケープします。
                case '\\' -> escaped.append("\\\\"); // バックスラッシュをエスケープします。
                case '\n' -> escaped.append("\\n"); // 改行をエスケープします。
                case '\r' -> escaped.append("\\r"); // 復帰をエスケープします。
                case '\t' -> escaped.append("\\t"); // タブをエスケープします。
                default -> { // それ以外の文字を処理します。
                    if (c < 0x20) { // 残りの制御文字を判定します。
                        escaped.append(String.format("\\u%04x", (int) c)); // 制御文字を Unicode エスケープに変換します。
                    } else { // 通常の文字を処理します。
                        escaped.append(c); // 元の文字をそのまま追加します。
                    } // 制御文字の判定を終えます。
                } // それ以外の文字の処理を終えます。
            } // 現在の文字の変換を終えます。
        } // すべての文字の変換を終えます。
        return escaped.toString(); // 変換した文字列を返します。
    } // エスケープ処理を終えます。

    // カテゴリが正しい選択肢か確認する
    private static boolean isValidCategory(String category) {
        return category != null && List.of(
                "買い物", "勉強", "家事", "仕事",
                "予定", "その他", "急ぎ", "趣味").contains(category);
    }

    // カテゴリのプルダウンを作る
    private static String categorySelect(String selectedCategory) {
        String[] categories = {
                "買い物", "勉強", "家事", "仕事",
                "予定", "その他", "急ぎ", "趣味"
        };

        String html = "<select name='category' required>";
        html += "<option value=''>カテゴリを選択</option>";

        for (String category : categories) {
            String selected = "";

            if (category.equals(selectedCategory)) {
                selected = " selected";
            }

            html += "<option value='" + category + "'" + selected + ">"
                    + category + "</option>";
        }

        html += "</select>";
        return html;
    }

    // HTMLで特別な意味を持つ文字を変換する
    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static void handleRequest(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                respond(exchange);
            } catch (SQLException e) {
                System.err.println("Todo のデータベース操作に失敗しました: " + e.getMessage());
                exchange.sendResponseHeaders(500, -1);
            }
        }
    }

    private static void respond(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        String message;
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        if (path.equals("/add") && method.equals("POST")) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            // タイトルと締め切り日を別々に取得する
            String title = "";
            String dueDate = null;
            String category = null;

            for (String field : body.split("&")) {
                if (field.startsWith("todo=")) {
                    title = URLDecoder.decode(field.substring(5), StandardCharsets.UTF_8);
                } else if (field.startsWith("dueDate=")) {
                    String date = URLDecoder.decode(field.substring(8), StandardCharsets.UTF_8);
                    if (!date.isEmpty()) {
                        dueDate = date;
                    }
                } else if (field.startsWith("category=")) {
                    category = URLDecoder.decode(field.substring(9), StandardCharsets.UTF_8);
                }
            }
            if (!title.isBlank() && isValidCategory(category)
                    && !addTodo(title, dueDate, category)) {
                exchange.sendResponseHeaders(409, -1); // Todo に付けられる番号を使い切いました。
                return;
            }
            redirectToList(exchange);
            return;

        } else if (path.equals("/edit") && method.equals("POST")) {
            // 編集対象のIDと新しいタイトルを取得する
            String query = exchange.getRequestURI().getQuery();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

            if (query != null && query.startsWith("id=")) {
                try {
                    int id = Integer.parseInt(query.substring(3).split("&")[0]);
                    // 編集したタイトルと締め切り日を取得する
                    String title = "";
                    String dueDate = null;
                    String category = null;

                    for (String field : body.split("&")) {
                        if (field.startsWith("todo=")) {
                            title = URLDecoder.decode(field.substring(5), StandardCharsets.UTF_8);
                        } else if (field.startsWith("dueDate=")) {
                            String date = URLDecoder.decode(field.substring(8), StandardCharsets.UTF_8);
                            if (!date.isEmpty()) {
                                dueDate = date;
                            }
                        } else if (field.startsWith("category=")) {
                            category = URLDecoder.decode(field.substring(9), StandardCharsets.UTF_8);
                        }
                    }

                    if (!title.isBlank() && isValidCategory(category)) {
                        editTodo(id, title, dueDate, category);
                    }
                } catch (IllegalArgumentException e) {
                    // 正しくない入力は無視する
                }
            }

            redirectToList(exchange);
            return;
        } else if (path.equals("/deleteCompleted") && method.equals("POST")) {
            deleteCompletedTodos();
            redirectToList(exchange);
            return;

        } else if ((path.equals("/done") || path.equals("/delete")) && method.equals("GET")) {
            String query = exchange.getRequestURI().getQuery();
            if (query != null && query.startsWith("id=") && query.length() > 3) {
                try {
                    int id = Integer.parseInt(query.substring(3).split("&")[0]);
                    if (path.equals("/done")) {
                        updateTodo("UPDATE todos SET done = 1 - done WHERE id = ?", id);
                    } else {
                        updateTodo("DELETE FROM todos WHERE id = ?", id);
                    }
                } catch (NumberFormatException e) {
                    // 整数に変換できない番号は無視します。
                }
            }
            redirectToList(exchange);
            return;
        } else if (path.equals("/")) { // 「/」を開いたときにフォームと一覧を表示します。
            // 編集対象のIDを取得する
            int editId = -1;
            int noticeEditId = -1;
            String query = exchange.getRequestURI().getQuery();

            if (query != null && query.startsWith("noticeEdit=")) {
                try {
                    noticeEditId = Integer.parseInt(
                            query.substring(11).split("&")[0]);
                } catch (NumberFormatException e) {
                    noticeEditId = -1;
                }
            }
            if (query != null && query.startsWith("edit=")) {
                try {
                    editId = Integer.parseInt(query.substring(5).split("&")[0]);
                } catch (NumberFormatException e) {
                    editId = -1;
                }
            }
            String html = "<!doctype html><html lang='ja'><head>"
                    + "<meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>"
                    + "<title>私のToDoリスト</title>"
                    + "<style>"
                    + ":root {"
                    + "  --green: #8DBB55;"
                    + "  --light-green: #F0F7E8;"
                    + "  --yellow: #F6D58A;"
                    + "  --red: #D94F45;"
                    + "  --text: #263A29;"
                    + "  --muted: #687568;"
                    + "  --border: #D9DFD5;"
                    + "}"
                    + "* { box-sizing: border-box; }"
                    + "body {"
                    + "  max-width: 950px;"
                    + "  width: 90%;" + "  margin: 40px auto;"
                    + "  padding: 0 24px;"
                    + "  background: #FFFFFF;"
                    + "  color: var(--text);"
                    + "  font-family: 'Hiragino Sans', 'Yu Gothic', sans-serif;"
                    + "  font-size: 15px;"
                    + "  line-height: 1.7;"
                    + "}"
                    + "h1 {"
                    + "  font-size: 28px;"
                    + "  margin: 0 0 24px;"
                    + "  padding-bottom: 16px;"
                    + "  border-bottom: 2px solid var(--green);"
                    + "}"
                    + "h2 { font-size: 20px; }"
                    + "a { color: #527D32; }"
                    + "/* 入力欄・ボタンの装飾 */"
                    + "input, select, button {"
                    + "  font: inherit;"
                    + "  padding: 8px 12px;"
                    + "  border: 1px solid var(--border);"
                    + "  border-radius: 6px;"
                    + "  background: white;"
                    + "  color: var(--text);"
                    + "}"
                    + "input:focus, select:focus {"
                    + "  outline: 2px solid var(--green);"
                    + "  outline-offset: 1px;"
                    + "}"
                    + "button { cursor: pointer; }"
                    + "button:hover { background: var(--light-green); }"
                    + "button:disabled { opacity: 0.5; cursor: not-allowed; }"

                    + "/* 新規追加フォーム */"
                    + "form[action^='/add'] {"
                    + "  display: flex;"
                    + "  flex-wrap: wrap;"
                    + "  gap: 8px;"
                    + "  margin: 24px 0;"
                    + "}"
                    + "form[action^='/add'] input[name='todo'] {"
                    + "  flex: 1;"
                    + "  min-width: 150px;"
                    + "}"
                    + "form[action^='/add'] button {"
                    + "  background: var(--green);"
                    + "  border-color: var(--green);"
                    + "  font-weight: bold;"
                    + "}"

                    + "/* カテゴリボタン */"
                    + ".category-filter { margin: 24px 0; }"
                    + ".category-filter p { margin-bottom: 8px; }"
                    + ".category-button {"
                    + "  display: inline-block;"
                    + "  padding: 5px 14px;"
                    + "  margin: 0 4px 6px 0;"
                    + "  border: 1px solid var(--border);"
                    + "  border-radius: 20px;"
                    + "  text-decoration: none;"
                    + "  color: var(--text);"
                    + "  font-size: 14px;"
                    + "}"
                    + ".category-button:hover {"
                    + "  background: var(--light-green);"
                    + "}"
                    + ".category-button.active {"
                    + "  background: var(--green);"
                    + "  border-color: var(--green);"
                    + "  font-weight: bold;"
                    + "}"

                    + "/* 表示切り替えボタン */"
                    + ".view-switch {"
                    + "  display: flex;"
                    + "  gap: 6px;"
                    + "  margin-top: 12px;"
                    + "  margin-bottom: 8px;"
                    + "}" + ".view-switch .active {"
                    + "  background: var(--light-green);"
                    + "  border-color: var(--green);"
                    + "  font-weight: bold;"
                    + "}"

                    + "/* 並べ替え・検索欄 */"
                    + "form[method='get'] {"
                    + "  font-size: 13px;"
                    + "  color: var(--muted);"
                    + "  margin-bottom: 24px;"
                    + "}"
                    + "form[method='get'] input,"
                    + "form[method='get'] select,"
                    + "form[method='get'] button {"
                    + "  margin: 3px;"
                    + "}"
                    + "/* 2カラムレイアウト */"
                    + ".layout {"
                    + "  display: grid;"
                    + "  grid-template-columns: 260px minmax(0, 1fr);"
                    + "  gap: 28px;" + "  align-items: start;"
                    + "}"
                    + ".sidebar {"
                    + "  padding-right: 20px;"
                    + "  border-right: 1px solid var(--border);"
                    + "}"
                    + ".main-content { min-width: 0; }"
                    + ".main-content form[action^='/add'] {"
                    + "  margin-top: 0;"
                    + "}"
                    + "@media (max-width: 800px) {"
                    + "  .layout { grid-template-columns: 1fr; }"
                    + "  .sidebar {"
                    + "    border-right: none;"
                    + "    padding-right: 0;"
                    + "  }"
                    + "}"
                    + "/* Todo一覧 */"
                    + ".todo-list {"
                    + "  list-style: none;"
                    + "  padding: 0;"
                    + "  margin: 0;"
                    + "}"
                    + ".todo-list li {"
                    + "  padding: 12px 0;"
                    + "  border-bottom: 1px solid var(--border);"
                    + "  overflow-wrap: anywhere;"
                    + "}"
                    + ".todo-list li:last-child {"
                    + "  border-bottom: none;"
                    + "}"
                    + ".category-label {"
                    + "  display: inline-block;"
                    + "  background: var(--light-green);"
                    + "  border-radius: 4px;"
                    + "  padding: 2px 8px;"
                    + "  margin-right: 8px;"
                    + "  font-size: 12px;"
                    + "  color: #527D32;"
                    + "}"
                    + ".due-date {"
                    + "  font-size: 12px;"
                    + "  color: var(--muted);"
                    + "}"
                    + ".completed-title {"
                    + "  text-decoration: line-through;"
                    + "  color: var(--muted);"
                    + "}"
                    + ".completed-group {"
                    + "  background: var(--light-green);"
                    + "  border-radius: 8px;"
                    + "  padding: 12px 16px;"
                    + "  margin: 20px 0;"
                    + "}"
                    + ".completed-group summary {"
                    + "  cursor: pointer;"
                    + "  font-weight: bold;"
                    + "}"
                    + "/* 達成率・進捗バー */"
                    + ".summary-box {"
                    + "  border: 1px solid var(--border);"
                    + "  border-radius: 8px;"
                    + "  padding: 16px;"
                    + "  margin-bottom: 20px;"
                    + "}"
                    + ".progress-heading {"
                    + "  display: flex;"
                    + "  justify-content: space-between;"
                    + "  align-items: center;"
                    + "  margin-bottom: 8px;"
                    + "}"
                    + ".progress-number {"
                    + "  font-size: 26px;"
                    + "  font-weight: bold;"
                    + "  color: #527D32;"
                    + "}"
                    + "progress {"
                    + "  display: block;"
                    + "  width: 100%;"
                    + "  height: 10px;"
                    + "  border: none;"
                    + "  border-radius: 10px;"
                    + "  overflow: hidden;"
                    + "  background: #EDF1E9;"
                    + "}"
                    + "progress::-webkit-progress-bar {"
                    + "  background: #EDF1E9;"
                    + "}"
                    + "progress::-webkit-progress-value {"
                    + "  background: var(--green);"
                    + "  border-radius: 10px;"
                    + "}"
                    + "progress::-moz-progress-bar {"
                    + "  background: var(--green);"
                    + "  border-radius: 10px;"
                    + "}"
                    + ".summary-counts {"
                    + "  display: grid;"
                    + "  grid-template-columns: repeat(3, 1fr);"
                    + "  text-align: center;"
                    + "  margin-top: 14px;"
                    + "  font-size: 12px;"
                    + "  color: var(--muted);"
                    + "}"
                    + ".summary-counts strong {"
                    + "  display: block;"
                    + "  font-size: 20px;"
                    + "  color: var(--text);"
                    + "}"
                    + "/* スクロールバーによる横ズレ防止 */"
                    + "html { scrollbar-gutter: stable; }"
                    + "/* 締切のお知らせ */"
                    + ".notice {"
                    + "  border: 1px solid;"
                    + "  border-radius: 8px;"
                    + "  padding: 12px;"
                    + "  margin-bottom: 16px;"
                    + "}"
                    + ".notice h2 {"
                    + "  font-size: 16px;"
                    + "  margin: 0 0 8px;"
                    + "}"
                    + ".notice.overdue {"
                    + "  background: #FFF0EE;"
                    + "  border-color: #F2D1CC;"
                    + "}"
                    + ".notice.overdue h2,"
                    + ".notice.overdue strong {"
                    + "  color: #B63C34;"
                    + "}"
                    + ".notice.upcoming {"
                    + "  background: #FFF7E5;"
                    + "  border-color: var(--yellow);"
                    + "}"
                    + ".notice.upcoming h2,"
                    + ".notice.upcoming strong {"
                    + "  color: #916721;"
                    + "}"
                    + ".notice ul {"
                    + "  list-style: none;"
                    + "  padding: 0;"
                    + "  margin: 0;"
                    + "}"
                    + ".notice li {"
                    + "  padding: 10px 0;"
                    + "  border-top: 1px solid rgba(0,0,0,0.08);"
                    + "  overflow-wrap: anywhere;"
                    + "}"
                    + ".notice-title {"
                    + "  display: block;"
                    + "  font-size: 14px;"
                    + "  font-weight: bold;"
                    + "}"
                    + ".notice-date {"
                    + "  display: block;"
                    + "  font-size: 12px;"
                    + "  color: var(--muted);"
                    + "}"
                    + ".notice-bottom {"
                    + "  display: flex;"
                    + "  align-items: center;"
                    + "  flex-wrap: wrap;"
                    + "  gap: 6px;"
                    + "  font-size: 12px;"
                    + "}"
                    + ".notice-bottom strong { margin-right: auto; }"
                    + ".notice-bottom a { white-space: nowrap; }"
                    + ".notice-edit {"
                    + "  display: flex;"
                    + "  flex-direction: column;"
                    + "  gap: 6px;"
                    + "}"
                    + ".notice-edit input,"
                    + ".notice-edit select {"
                    + "  width: 100%;"
                    + "  min-width: 0;"
                    + "}"
                    + "/* 完了チェックボックス */"
                    + ".todo-checkbox {"
                    + "  width: 18px;"
                    + "  height: 18px;"
                    + "  margin: 0 10px 0 0;"
                    + "  padding: 0;"
                    + "  accent-color: var(--green);"
                    + "  vertical-align: middle;"
                    + "  cursor: pointer;"
                    + "}"
                    + ".notice-days {"
                    + "  display: block;"
                    + "  font-size: 14px;"
                    + "  margin-bottom: 2px;"
                    + "}"
                    + ".notice-bottom { justify-content: flex-end; }"
                    + "/* 完了済みブロック内のカテゴリラベル */"
+ ".completed-group .category-label {"
+ "  background: #FFFFFF;"
+ "  border: 1px solid #C5D8B4;"
+ "}"
+ "/* 操作リンクのボタン装飾 */"
+ ".todo-list a, .notice a, form a {"
+ "  display: inline-block;"
+ "  padding: 3px 10px;"
+ "  border: 1px solid var(--border);"
+ "  border-radius: 6px;"
+ "  background: #FFFFFF;"
+ "  color: var(--muted);"
+ "  font-size: 12px;"
+ "  text-decoration: none;"
+ "  white-space: nowrap;"
+ "  cursor: pointer;"
+ "}"
+ ".todo-list a:hover, .notice a:hover, form a:hover {"
+ "  background: var(--light-green);"
+ "  border-color: var(--green);"
+ "}"
+ "/* 編集ボタン */"
+ "a[href^='/?edit='], a[href^='/?noticeEdit='] {"
+ "  border-color: var(--green);"
+ "  color: #527D32;"
+ "}"
+ "/* お知らせの完了ボタン */"
+ ".notice a[href^='/done?'] {"
+ "  background: var(--green);"
+ "  border-color: var(--green);"
+ "  color: var(--text);"
+ "}"
+ "/* リセットボタン */"
+ "form[method='get'] a {"
+ "  font-size: 13px;"
+ "  padding: 8px 12px;"
+ "  margin: 3px;"
+ "}"
                    + "</style>"
                    + "</head><body><h1><a href='/' style='color:inherit;text-decoration:none;'>🍀 私のToDoリスト</a></h1>";
            String filterQuery = exchange.getRequestURI().getRawQuery();
            String filterCategory = "";
            String filterStatus = "all";
            String sortOrder = "dueNear";
            String keyword = "";
            String viewMode = "group";

            if (filterQuery != null) {
                for (String field : filterQuery.split("&")) {
                    if (field.startsWith("filter=")) {
                        filterCategory = URLDecoder.decode(
                                field.substring(7), StandardCharsets.UTF_8);
                    } else if (field.startsWith("status=")) {
                        filterStatus = field.substring(7);
                    } else if (field.startsWith("view=")) {
                        viewMode = field.substring(5);
                    } else if (field.startsWith("sort=")) {
                        sortOrder = field.substring(5);
                    } else if (field.startsWith("keyword=")) {
                        keyword = URLDecoder.decode(
                                field.substring(8), StandardCharsets.UTF_8);
                    }
                }
            }

            // 全Todoを読み込んで締切のお知らせを表示する
            List<Todo> todos = readTodos(); // 現在の表示条件をまとめる
            String listQuery = "filter="
                    + java.net.URLEncoder.encode(filterCategory, StandardCharsets.UTF_8)
                    + "&status="
                    + java.net.URLEncoder.encode(filterStatus, StandardCharsets.UTF_8)
                    + "&sort="
                    + java.net.URLEncoder.encode(sortOrder, StandardCharsets.UTF_8)
                    + "&keyword="
                    + java.net.URLEncoder.encode(keyword, StandardCharsets.UTF_8)
                    + "&view="
                    + java.net.URLEncoder.encode(viewMode, StandardCharsets.UTF_8);
            html += "<div class='layout'>";

            html += "<aside class='sidebar'>";
            html += "<!-- SUMMARY -->";
            html += deadlineNotice(todos, listQuery, noticeEditId);
            html += "</aside>";

            html += "<main class='main-content'>";
            html += "<form method='post' action='/add?"
                    + escapeHtml(listQuery) + "'>"
                    + categorySelect(null)
                    + "<input name='todo' placeholder='Todoを入力' required>"
                    + "<input type='date' name='dueDate'>"
                    + "<button>追加</button>"
                    + "</form>";
            // カテゴリ絞り込み用のフォーム
            html += "<div class='category-filter'>"
                    + "<p>カテゴリで絞り込む</p>";

            String[] filterCategories = {
                    "", "買い物", "勉強", "家事", "仕事",
                    "予定", "その他", "急ぎ", "趣味", "未分類"
            };

            for (String category : filterCategories) {
                String categoryLabel = category.isEmpty() ? "すべて" : category;

                String active = category.equals(filterCategory)
                        ? " active"
                        : "";

                String categoryQuery = "filter="
                        + java.net.URLEncoder.encode(category, StandardCharsets.UTF_8)
                        + "&status=" + java.net.URLEncoder.encode(filterStatus, StandardCharsets.UTF_8)
                        + "&sort=" + java.net.URLEncoder.encode(sortOrder, StandardCharsets.UTF_8)
                        + "&keyword=" + java.net.URLEncoder.encode(keyword, StandardCharsets.UTF_8)
                        + "&view=" + java.net.URLEncoder.encode(viewMode, StandardCharsets.UTF_8);
                html += "<a class='category-button" + active
                        + "' href='/?" + escapeHtml(categoryQuery) + "'>"
                        + escapeHtml(categoryLabel) + "</a> ";
            }

            html += "</div>";

            html += "<form method='get' action='/'>"
                    + "<input type='hidden' name='filter' value='"
                    + escapeHtml(filterCategory) + "'>"
                    + "<label>並べ替え：</label>"
                    + "<select name='sort'>"
                    + "<option value='old'"
                    + (sortOrder.equals("old") ? " selected" : "") + ">古い順</option>"
                    + "<option value='new'"
                    + (sortOrder.equals("new") ? " selected" : "") + ">新しい順</option>"
                    + "<option value='name'"
                    + (sortOrder.equals("name") ? " selected" : "") + ">名前順</option>"
                    + "<option value='dueNear'"
                    + (sortOrder.equals("dueNear") ? " selected" : "") + ">締切が近い順</option>"
                    + "<option value='dueFar'"
                    + (sortOrder.equals("dueFar") ? " selected" : "") + ">締切が遠い順</option>"
                    + "</select>"
                    + "<label>キーワード：</label>"
                    + "<input type='search' name='keyword' "
                    + "placeholder='タイトルを検索' value='"
                    + escapeHtml(keyword) + "'>"
                    + "<button type='submit' name='view' value='"
                    + escapeHtml(viewMode) + "'>適用</button>"
                    + " <a href='/?view=" + escapeHtml(viewMode) + "'>リセット</a>"
                    + "<div class='view-switch'>"
                    + "<button type='submit' name='view' value='list' class='"
                    + (viewMode.equals("list") ? "active" : "") + "'>一覧表示</button>"
                    + "<button type='submit' name='view' value='group' class='"
                    + (viewMode.equals("group") ? "active" : "") + "'>グループ表示</button>"
                    + "</div>"
                    + "</form>"; // データベース全体の完了済みTodoの件数を数える
            int allDoneCount = 0;

            for (Todo todo : todos) {
                if (todo.isDone()) {
                    allDoneCount++;
                }
            }

            // 選択されたカテゴリでTodoを絞り込む
            if (!filterCategory.isEmpty()) {
                List<Todo> filteredTodos = new ArrayList<>();

                for (Todo todo : todos) {
                    String category = todo.getCategory();

                    if (category == null) {
                        category = "未分類";
                    }

                    if (filterCategory.equals(category)) {
                        filteredTodos.add(todo);
                    }
                }

                todos = filteredTodos;
            }

            // Todoの件数を計算する
            // キーワードでTodoを絞り込む
            if (!keyword.isBlank()) {
                String searchWord = keyword.trim().toLowerCase(java.util.Locale.ROOT);

                todos.removeIf(todo -> !todo.getTitle().toLowerCase(java.util.Locale.ROOT).contains(searchWord));
            }
            if (sortOrder.equals("new")) {
                Collections.reverse(todos);
            } else if (sortOrder.equals("name")) {
                todos.sort((a, b) -> a.getTitle().compareTo(b.getTitle()));
            } else if (sortOrder.equals("dueNear")) {
                todos.sort(java.util.Comparator.comparing(
                        Todo::getDueDate,
                        java.util.Comparator.nullsLast(
                                java.util.Comparator.naturalOrder())));
            } else if (sortOrder.equals("dueFar")) {
                todos.sort(java.util.Comparator.comparing(
                        Todo::getDueDate,
                        java.util.Comparator.nullsLast(
                                java.util.Comparator.reverseOrder())));
            }
            int totalCount = todos.size();
            int doneCount = 0;

            for (Todo todo : todos) {
                if (todo.isDone()) {
                    doneCount++;
                }
            }

            int undoneCount = totalCount - doneCount;
            // 達成率を計算する
            int progress = 0;

            if (totalCount > 0) {
                progress = (int) Math.round((double) doneCount / totalCount * 100);
            }
            // 件数・達成率・進捗バーを左側に表示する
            String summaryHtml = "<div class='summary-box'>"
                    + "<div class='progress-heading'>"
                    + "<span>達成率</span>"
                    + "<span class='progress-number'>" + progress + "%</span>"
                    + "</div>"
                    + "<progress value='" + progress + "' max='100'></progress>"
                    + "<div class='summary-counts'>"
                    + "<div>全件<strong>" + totalCount + "</strong></div>"
                    + "<div>未完了<strong>" + undoneCount + "</strong></div>"
                    + "<div>完了<strong>" + doneCount + "</strong></div>"
                    + "</div>"
                    + "</div>";
            html = html.replace("<!-- SUMMARY -->", summaryHtml);
            List<List<Todo>> displayGroups = new ArrayList<>();

            if (viewMode.equals("group")) {
                List<Todo> undoneTodos = new ArrayList<>();
                List<Todo> doneTodos = new ArrayList<>();

                for (Todo todo : todos) {
                    if (todo.isDone()) {
                        doneTodos.add(todo);
                    } else {
                        undoneTodos.add(todo);
                    }
                }

                displayGroups.add(undoneTodos);
                displayGroups.add(doneTodos);
            } else {
                displayGroups.add(todos);
            }

            for (int i = 0; i < displayGroups.size(); i++) {
                List<Todo> group = displayGroups.get(i);

                if (viewMode.equals("group")) {
                    if (i == 0) {
                        html += "<h2>未完了（" + group.size() + "件）</h2>";
                    } else {
                        html += "<details open class='completed-group'>"
                                + "<summary>完了済み（" + group.size() + "件）</summary>";
                    }
                }

                if (group.isEmpty()) {
                    html += "<p>該当するTodoはありません</p>";
                } else {
                    html += "<ul class='todo-list'>";
                    for (Todo todo : group) {
                        String mark = ""; // ★変更 印は最初は空にしておきます。
                        if (todo.isDone()) { // ★変更 完了している項目だけ、印を付けます。
                            mark = " ✔"; // ★変更 タイトルの後ろに付ける印です。
                        } // ★変更 印を付ける処理を終えます。
                          // カテゴリの表示内容を決める
                        String categoryText = "未分類";

                        if (todo.getCategory() != null) {
                            categoryText = todo.getCategory();
                        }
                        String dueDateText = "未設定";

                        if (todo.getDueDate() != null) {
                            dueDateText = todo.getDueDate().replace("-", "/");
                        }
                        if (todo.getId() == editId) {
                            String currentDueDate = "";

                            if (todo.getDueDate() != null) {
                                currentDueDate = todo.getDueDate();
                            }

                            html += "<li id='todo-" + todo.getId()
                                    + "'><form method='post' action='/edit?id=" + todo.getId() + "&amp;"
                                    + escapeHtml(listQuery) + "'>"
                                    + categorySelect(todo.getCategory())
                                    + "<input name='todo' value='"
                                    + escapeHtml(todo.getTitle()) + "' required>"
                                    + "<input type='date' name='dueDate' value='" + escapeHtml(currentDueDate) + "'>"
                                    + "<button>保存</button>"
                                    + " <a href='/?" + escapeHtml(listQuery) + "'>取消</a>" + "</form></li>";
                        } else {
                            String titleClass = todo.isDone() ? "completed-title" : "todo-title";

                            html += "<li>"
                                    + "<input type='checkbox' class='todo-checkbox' aria-label='完了状態を切り替える'"
                                    + (todo.isDone() ? " checked" : "")
                                    + " onchange=\"location.href='/done?id=" + todo.getId()
                                    + "&amp;" + escapeHtml(listQuery) + "'\">"
                                    + "<span class='category-label'>" + escapeHtml(categoryText) + "</span>"
                                    + "<span class='" + titleClass + "'>" + escapeHtml(todo.getTitle()) + "</span>"
                                    + " <span class='due-date'>（締切：" + escapeHtml(dueDateText) + "）</span>"
                                    + " <a href='/?edit=" + todo.getId()
                                    + "&amp;" + escapeHtml(listQuery).replace("&amp;amp;", "&amp;") + "'>編集</a>"
                                    + " <a href='/delete?id="
                                    + todo.getId()
                                    + "&amp;" + escapeHtml(listQuery) + "'>削除</a></li>";
                        }
                    } // すべての項目を追加したら、繰り返しを終えます。
                    html += "</ul>";
                }

                if (viewMode.equals("group") && i == 1) {
                    html += "</details>";
                }
            }

            // 完了済みTodoの一括削除ボタン
            html += "<form method='post' action='/deleteCompleted?"
                    + escapeHtml(listQuery) + "'"
                    + " onsubmit=\"return confirm('表示条件に関係なく、すべての完了済みTodoを削除しますか？');\">"
                    + "<button type='submit'"
                    + (allDoneCount == 0 ? " disabled" : "")
                    + ">完了済みを一括削除（" + allDoneCount + "件）</button>" + "</form>";
            html += "</main>";
            html += "</div>";

            message = html
                    + "<script>"
                    + "history.scrollRestoration = 'manual';"
                    + "window.addEventListener('beforeunload', function() {"
                    + "  sessionStorage.setItem('todoScroll', window.scrollY);"
                    + "});"
                    + "window.addEventListener('load', function() {"
                    + "  const position = sessionStorage.getItem('todoScroll');"
                    + "  if (position !== null) {"
                    + "    window.scrollTo(0, Number(position));"
                    + "  }"
                    + "});"
                    + "</script>"
                    + "</body></html>";
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8"); // HTML の返事で、文字の読み取り方は UTF-8
            // だと伝えます。
        } else { // ★変更 /hello、/bye、/study の分岐を削除し、残りはここで受け取ります。
            message = "ページが見つかりません";
        }
        byte[] body = message.getBytes(StandardCharsets.UTF_8); // 文字を UTF-8 のルールで、送信できるデータに変えます。
        exchange.sendResponseHeaders(200, body.length); // 成功を表す 200 と、送るデータの長さを伝えます。
        exchange.getResponseBody().write(body); // 文字のデータをブラウザに送ります。
    }

    // 締切超過・締切間近のお知らせを作る
    private static String deadlineNotice(List<Todo> todos, String listQuery, int noticeEditId) {
        LocalDate today = LocalDate.now();

        List<Todo> deadlineTodos = new ArrayList<>(todos);

        deadlineTodos.sort(java.util.Comparator.comparing(
                Todo::getDueDate,
                java.util.Comparator.nullsLast(
                        java.util.Comparator.naturalOrder())));

        String overdueHtml = "";
        String upcomingHtml = "";

        int overdueCount = 0;
        int upcomingCount = 0;

        for (Todo todo : deadlineTodos) {
            if (todo.isDone() || todo.getDueDate() == null
                    || todo.getDueDate().isBlank()) {
                continue;
            }

            LocalDate dueDate;

            try {
                dueDate = LocalDate.parse(todo.getDueDate());
            } catch (java.time.format.DateTimeParseException e) {
                continue;
            }

            long days = ChronoUnit.DAYS.between(today, dueDate);

            String title = escapeHtml(todo.getTitle());
            String date = escapeHtml(todo.getDueDate().replace("-", "/"));
            String actions = " <a href='/?noticeEdit=" + todo.getId()
                    + "&amp;" + escapeHtml(listQuery)
                    + "'>編集</a>"
                    + " <a href='/done?id=" + todo.getId()
                    + "&amp;" + escapeHtml(listQuery)
                    + "'>完了</a>";

            if (todo.getId() == noticeEditId) {
                title = "<form class='notice-edit' method='post' action='/edit?id="
                        + todo.getId()
                        + "&amp;" + escapeHtml(listQuery) + "'>"
                        + categorySelect(todo.getCategory())
                        + "<input name='todo' value='"
                        + escapeHtml(todo.getTitle()) + "' required>"
                        + "<input type='date' name='dueDate' value='"
                        + escapeHtml(todo.getDueDate()) + "'>"
                        + "<button type='submit'>保存</button>"
                        + " <a href='/?" + escapeHtml(listQuery)
                        + "'>取消</a></form>";

                if (days < 0) {
                    overdueCount++;
                    overdueHtml += "<li>" + title + "</li>";
                } else if (days <= 3) {
                    upcomingCount++;
                    upcomingHtml += "<li>" + title + "</li>";
                }

                continue;
            }
            if (days < 0) {
                overdueCount++;

                overdueHtml += "<li>"
                        + "<strong class='notice-days'>" + (-days) + "日超過</strong>"
                        + "<span class='notice-title'>" + title + "</span>"
                        + "<span class='notice-date'>" + date + "</span>"
                        + "<div class='notice-bottom'>"
                        + actions + "</div></li>";
            } else if (days <= 3) {
                upcomingCount++;

                String remaining = days == 0 ? "今日"
                        : days == 1 ? "明日"
                                : "あと" + days + "日";

                upcomingHtml += "<li>"
                        + "<strong class='notice-days'>" + remaining + "</strong>"
                        + "<span class='notice-title'>" + title + "</span>"
                        + "<span class='notice-date'>" + date + "</span>"
                        + "<div class='notice-bottom'>"
                        + actions + "</div></li>";
            }
        }

        String html = "";

        if (overdueCount > 0) {
            html += "<section class='notice overdue'>"
                    + "<h2>🐞 締切超過（" + overdueCount + "件）</h2>" + "<ul>" + overdueHtml + "</ul>"
                    + "</section>";
        }

        if (upcomingCount > 0) {
            html += "<section class='notice upcoming'>"
                    + "<h2>🐝 締切間近（" + upcomingCount + "件）</h2>" + "<ul>" + upcomingHtml + "</ul>"
                    + "</section>";
        }

        return html;
    }

    private static void redirectToList(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        List<String> conditions = new ArrayList<>();

        if (query != null) {
            for (String field : query.split("&")) {
                if (field.startsWith("filter=")
                        || field.startsWith("status=")
                        || field.startsWith("sort=")
                        || field.startsWith("keyword=")
                        || field.startsWith("view=")) {
                    conditions.add(field);
                }
            }
        }

        String location = "/";

        if (!conditions.isEmpty()) {
            location += "?" + String.join("&", conditions);
        }

        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(303, -1);
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(DATABASE_URL);
    }

    private static void initializeDatabase() throws SQLException, IOException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            // テーブル作成と CSV の移行を同じトランザクションで確定します。
            connection.setAutoCommit(false);
            try {
                boolean tableExists;
                try (ResultSet result = statement.executeQuery(
                        "SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = 'todos'")) {
                    tableExists = result.next();
                }
                if (!tableExists) {
                    statement.executeUpdate("""
                            CREATE TABLE IF NOT EXISTS todos (
                                id INTEGER PRIMARY KEY AUTOINCREMENT,
                                title TEXT NOT NULL,
                                done INTEGER NOT NULL DEFAULT 0 CHECK (done IN (0, 1))
                            )
                            """);
                    importCsv(connection);
                }
                // 締め切り日の項目が存在するか確認する
                boolean hasDueDate = false;

                try (ResultSet columns = statement.executeQuery("PRAGMA table_info(todos)")) {
                    while (columns.next()) {
                        if (columns.getString("name").equals("due_date")) {
                            hasDueDate = true;
                        }
                    }
                }

                // 締め切り日の項目がなければ追加する
                if (!hasDueDate) {
                    statement.executeUpdate("ALTER TABLE todos ADD COLUMN due_date TEXT");
                }
                // カテゴリの項目が存在するか確認する
                boolean hasCategory = false;

                try (ResultSet columns = statement.executeQuery("PRAGMA table_info(todos)")) {
                    while (columns.next()) {
                        if (columns.getString("name").equals("category")) {
                            hasCategory = true;
                        }
                    }
                }

                // カテゴリの項目がなければ追加する
                if (!hasCategory) {
                    statement.executeUpdate("ALTER TABLE todos ADD COLUMN category TEXT");
                }
                connection.commit();
            } catch (SQLException | IOException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    private static void importCsv(Connection connection) throws IOException, SQLException {
        List<String> lines;
        try {
            lines = Files.readAllLines(CSV_FILE, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return;
        }

        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO todos (id, title, done) VALUES (?, ?, ?)")) {
            for (int i = 0; i < lines.size(); i++) {
                String[] fields = lines.get(i).split(",", 3);
                if (fields.length != 3 || (!fields[1].equals("0") && !fields[1].equals("1"))) {
                    throw new IOException("todos.csv の形式が正しくありません。行番号 " + (i + 1));
                }
                int id;
                try {
                    id = Integer.parseInt(fields[0]);
                } catch (NumberFormatException e) {
                    throw new IOException("todos.csv の番号が正しくありません。行番号 " + (i + 1), e);
                }
                String title = fields[2];
                if (title.length() >= 2 && title.startsWith("\"") && title.endsWith("\"")) {
                    title = title.substring(1, title.length() - 1).replace("\"\"", "\"");
                }
                title = title.replace("%0D", "\r").replace("%0A", "\n").replace("%25", "%");
                statement.setInt(1, id);
                statement.setString(2, title);
                statement.setBoolean(3, fields[1].equals("1"));
                statement.executeUpdate();
            }
        }
    }

    private static List<Todo> readTodos() throws SQLException {
        List<Todo> todos = new ArrayList<>();
        try (Connection connection = connect();
                Statement statement = connection.createStatement();
                ResultSet rows = statement
                        .executeQuery("SELECT id, title, done, due_date, category FROM todos ORDER BY id")) {
            while (rows.next()) {
                Todo todo = new Todo(rows.getInt("id"), rows.getString("title"));
                todo.setDone(rows.getBoolean("done"));
                todo.setDueDate(rows.getString("due_date")); // 締め切り日を読み込みます。
                todo.setCategory(rows.getString("category")); // カテゴリを読み込みます。
                todos.add(todo);
            }
        }
        return todos;
    }

    private static boolean addTodo(String title, String dueDate, String category) throws SQLException {
        try (Connection connection = connect();
                PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO todos (title, due_date, category)
                        SELECT ?, ?, ? WHERE COALESCE((SELECT seq FROM sqlite_sequence WHERE name = 'todos'), 0) < ?
                        """)) {
            statement.setString(1, title);
            statement.setString(2, dueDate);
            statement.setString(3, category);
            statement.setInt(4, Integer.MAX_VALUE);
            return statement.executeUpdate() == 1;
        }
    }

    // Todoのタイトル・締め切り日・カテゴリを更新する
    private static void editTodo(int id, String title, String dueDate, String category) throws SQLException {
        try (Connection connection = connect();
                PreparedStatement statement = connection.prepareStatement(
                        "UPDATE todos SET title = ?, due_date = ?, category = ? WHERE id = ?")) {
            statement.setString(1, title);
            statement.setString(2, dueDate);
            statement.setString(3, category);
            statement.setInt(4, id);
            statement.executeUpdate();
        }
    }

    // 完了済みTodoを一括削除する
    private static void deleteCompletedTodos() throws SQLException {
        try (Connection connection = connect();
                PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM todos WHERE done = 1")) {
            statement.executeUpdate();
        }
    }

    private static void updateTodo(String sql, int id) throws SQLException {
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.executeUpdate();
        }
    }

    static class Todo { // ★変更 やること 1 件分をまとめます。
        private final int id; // ★変更 項目の番号です。作ったあとで変えません。
        private final String title; // ★変更 やることの内容です。作ったあとで変えません。
        private boolean done; // ★変更 終わったかどうかを覚えます。
        private String dueDate; // 締め切り日を覚えます。
        private String category; // カテゴリを覚えます。

        Todo(int id, String title) { // ★変更 new で作るときに、番号とタイトルを受け取ります。
            this.id = id; // ★変更 受け取った番号を、この Todo の番号にします。
            this.title = title; // ★変更 受け取ったタイトルを、この Todo のタイトルにします。
            this.done = false; // ★変更 作った時点では未完了にします。
            this.dueDate = null; // 最初は締め切り日を未設定にします。
            this.category = null; // 最初は未分類にします。
        } // ★変更 最初の設定を終えます。

        int getId() { // ★変更 番号を読み出します。
            return id; // ★変更 番号を返します。
        } // ★変更

        String getTitle() { // ★変更 タイトルを読み出します。
            return title; // ★変更 タイトルを返します。
        } // ★変更

        boolean isDone() { // ★変更 完了しているかどうかを読み出します。
            return done; // ★変更 完了状態を返します。
        } // ★変更

        void setDone(boolean done) {
            this.done = done;
        }

        // 締め切り日を読み出す
        String getDueDate() {
            return dueDate;
        }

        // 締め切り日を書き換える
        void setDueDate(String dueDate) {
            this.dueDate = dueDate;
        }

        // カテゴリを読み出す
        String getCategory() {
            return category;
        }

        // カテゴリを書き換える
        void setCategory(String category) {
            this.category = category;
        }
    } // Todo の終わりです。
} // App の終わりです。
