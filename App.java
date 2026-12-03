import com.sun.net.httpserver.HttpServer; // Webページの要求を受け取って返事をする仕組みを使います。
import java.io.IOException; // ファイルの読み書きで起きた問題を扱います。
import java.net.InetSocketAddress; // 待ち受けに使う番号を指定するために使います。
import java.net.URLDecoder; // URL用に変換された文字を元に戻すために使います。
import java.nio.charset.StandardCharsets; // 文字の読み取り方に UTF-8 を指定するために使います。
import java.nio.file.Files; // ファイルを読み書きします。
import java.nio.file.NoSuchFileException; // 保存ファイルが存在しない場合を見分けます。
import java.nio.file.Path; // 保存先のパスを指定します。
import java.nio.file.StandardCopyOption; // 保存ファイルを置き換える方法を指定します。
import java.util.ArrayList; // 項目を追加できる一覧を作るために使います。
import java.util.List; // 項目を順番に並べる一覧を扱うために使います。
public class App { // プログラムをまとめる App という入れ物を作ります。
    static List<Todo> todos = new ArrayList<>(); // ★変更 やることを順番に入れる一覧です。
    static long nextId = 1; // 最大の int の次の番号まで保持します。
    private static final Path TODO_FILE = Path.of("todos.csv"); // 作業フォルダー内の保存先です。

    public static void main(String[] args) throws Exception { // ここから実行し、問題が起きたら呼び出し元に伝えます。
        load(); // 保存した一覧と次の番号を読み込んでから起動します。
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0); // 8080 番で待ち受けるサーバーを用意します。
        server.createContext("/", exchange -> { // 「/」への要求を受け取ったとき、ここに書いた処理を実行します。
            String path = exchange.getRequestURI().getPath(); // ★変更 アクセス先のパス（住所の /add などの部分）を取り出します。
            String method = exchange.getRequestMethod(); // GET（表示の要求）か POST（フォームの送信）かを取り出します。
            String message;
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8"); // 普通の文字だけの返事で、文字の読み取り方は UTF-8 だと伝えます。
            if (path.equals("/add") && method.equals("POST")) { // 「/add」にフォームが送信されたときに実行します。
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8); // 送られたデータを UTF-8 で文字に直します。
                String value = body.substring(5); // 先頭の「todo=」の5文字を飛ばして入力を取り出します。
                String title = URLDecoder.decode(value, StandardCharsets.UTF_8); // ★変更 送信用に変換された文字を元に戻し、タイトルにします。
                if (!title.isEmpty()) { // ★変更 入力が空でないときだけ追加します。
                    if (nextId > Integer.MAX_VALUE) { // Todo に付けられる番号を使い切ったか確認します。
                        exchange.sendResponseHeaders(409, -1); // 番号を再利用せず、追加できないことを返します。
                        exchange.close(); // 今回の応答を閉じます。
                        return; // 追加を取りやめます。
                    } // 番号の上限の確認を終えます。
                    todos.add(new Todo((int) nextId, title)); // 番号とタイトルを指定して Todo を追加します。
                    try { // 追加した一覧の保存を試みます。
                        save(); // 追加後の全件を保存します。
                    } catch (IOException e) { // 保存に失敗した場合に応答します。
                        todos.remove(todos.size() - 1); // 追加した項目を元に戻します。
                        exchange.sendResponseHeaders(500, -1); // 保存エラーを返します。
                        exchange.close(); // 今回の応答を閉じます。
                        return; // 追加処理を終えます。
                    } // 保存結果の処理を終えます。
                    nextId++; // 保存できたら次の番号に進みます。
                } // 空かどうかを確かめる処理を終えます。
                exchange.getResponseHeaders().set("Location", "/"); // ブラウザに戻り先が「/」だと伝えます。
                exchange.sendResponseHeaders(303, -1); // 303（指定されたページを開く合図）を、本文なしで返します。
                exchange.close(); // フォームの送信への返事を終えます。
                return; // ここで今回の処理を終えます。
            } else if (path.equals("/done") && method.equals("GET")) { // ★追加 「完了」のリンクが開かれたときに実行します。
                String query = exchange.getRequestURI().getQuery(); // ★追加 アドレスの「?」より後ろを取り出します。
                if (query != null && query.startsWith("id=") && query.length() > 3) { // ★追加 「id=」の後ろに文字があるか確かめます。
                    try { // ★追加 番号への変換を試みます。
                        int id = Integer.parseInt(query.substring(3)); // ★追加 「id=」の後ろを整数に変えます。
                        for (Todo todo : todos) { // ★追加 一覧を 1 件ずつ見ます。
                            if (todo.getId() == id && !todo.isDone()) { // 該当する未完了の項目を探します。
                                todo.setDone(true); // ★追加 番号が合った項目を完了にします。
                                try { // 完了後の一覧の保存を試みます。
                                    save(); // 完了後の全件を保存します。
                                } catch (IOException e) { // 保存に失敗した場合に応答します。
                                    todo.setDone(false); // 完了状態を元に戻します。
                                    exchange.sendResponseHeaders(500, -1); // 保存エラーを返します。
                                    exchange.close(); // 今回の応答を閉じます。
                                    return; // 完了処理を終えます。
                                } // 保存結果の処理を終えます。
                                break; // ★追加 項目を探すのを終えます。
                            } // ★追加 番号の確認を終えます。
                        } // ★追加 一覧を調べる処理を終えます。
                    } catch (NumberFormatException e) { // ★追加 整数に変えられなければ何も変えません。
                    } // ★追加 変換できなかった場合の処理を終えます。
                } // ★追加 「id=」の確認を終えます。
                exchange.getResponseHeaders().set("Location", "/"); // ★追加 ブラウザに一覧の場所を伝えます。
                exchange.sendResponseHeaders(303, -1); // ★追加 303（指定されたページを開く合図）を返します。
                exchange.close(); // ★追加 ブラウザへの返事を終えます。
                return; // ★追加 ここで今回の処理を終えます。
            } else if (path.equals("/delete") && method.equals("GET")) { // ★追加 「削除」のリンクが開かれたときに実行します。
                String query = exchange.getRequestURI().getQuery(); // ★追加 アドレスの「?」より後ろを取り出します。
                if (query != null && query.startsWith("id=") && query.length() > 3) { // ★追加 「id=」の後ろに文字があるか確かめます。
                    try { // ★追加 番号への変換を試みます。
                        int id = Integer.parseInt(query.substring(3)); // ★追加 「id=」の後ろを整数に変えます。
                        for (int i = 0; i < todos.size(); i++) { // 一覧を位置順に調べます。
                            if (todos.get(i).getId() == id) { // 削除する項目の番号を確認します。
                                Todo removed = todos.remove(i); // 項目を取り除き、保存に失敗したときに備えて保持します。
                                try { // 削除後の一覧の保存を試みます。
                                    save(); // 削除後の全件を保存します。
                                } catch (IOException e) { // 保存に失敗した場合に応答します。
                                    todos.add(i, removed); // 削除した項目を元の位置に戻します。
                                    exchange.sendResponseHeaders(500, -1); // 保存エラーを返します。
                                    exchange.close(); // 今回の応答を閉じます。
                                    return; // 削除処理を終えます。
                                } // 保存結果の処理を終えます。
                                break; // 削除する項目を探す処理を終えます。
                            } // 番号の確認を終えます。
                        } // 一覧を調べる処理を終えます。
                    } catch (NumberFormatException e) { // ★追加 整数に変えられなければ何も変えません。
                    } // ★追加 変換できなかった場合の処理を終えます。
                } // ★追加 「id=」の確認を終えます。
                exchange.getResponseHeaders().set("Location", "/"); // ★追加 ブラウザに一覧の場所を伝えます。
                exchange.sendResponseHeaders(303, -1); // ★追加 303（指定されたページを開く合図）を返します。
                exchange.close(); // ★追加 ブラウザへの返事を終えます。
                return; // ★追加 ここで今回の処理を終えます。
            } else if (path.equals("/")) { // 「/」を開いたときにフォームと一覧を表示します。
                String html = "<!doctype html><html lang='ja'><head>"
                        + "<meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>"
                        + "<title>私のToDoリスト</title>"
                        + "<style>body { max-width: 40rem; margin: 1.5rem auto; padding: 0 1rem; }"
                        + "h1 { font-size: 1.5rem; }</style>"
                        + "</head><body><h1>私のToDoリスト</h1>";
                html += "<form method='post' action='/add'><input name='todo'><button>追加</button></form>"; // 入力欄と追加ボタンを作ります。
                if (todos.isEmpty()) { // 一覧が 0 件なら、代わりにメッセージを表示します。
                    html += "<p>なんにもなし！</p>";
                } else {
                    html += "<ul>"; // HTML（ページの表示を指定する書き方）で、箇条書きを始めます。
                    for (Todo todo : todos) { // ★変更 一覧から Todo を順番に 1 件ずつ取り出します。
                        String mark = ""; // ★変更 印は最初は空にしておきます。
                        if (todo.isDone()) { // ★変更 完了している項目だけ、印を付けます。
                            mark = " ✔"; // ★変更 タイトルの後ろに付ける印です。
                        } // ★変更 印を付ける処理を終えます。
                        html += "<li>" + todo.getTitle() + mark + " <a href='/done?id=" + todo.getId() + "'>完了</a> <a href='/delete?id=" + todo.getId() + "'>削除</a></li>"; // ★追加 項目の番号を入れた「完了」「削除」のリンクを付けます。
                    } // すべての項目を追加したら、繰り返しを終えます。
                    html += "</ul>"; // 箇条書きを閉じます。
                }
                message = html + "</body></html>"; // ページ全体を返事の中身にします。
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8"); // HTML の返事で、文字の読み取り方は UTF-8 だと伝えます。
            } else { // ★変更 /hello、/bye、/study の分岐を削除し、残りはここで受け取ります。
                message = "ページが見つかりません";
            }
            byte[] body = message.getBytes("UTF-8"); // 文字を UTF-8 のルールで、送信できるデータに変えます。
            exchange.sendResponseHeaders(200, body.length); // 成功を表す 200 と、送るデータの長さを伝えます。
            exchange.getResponseBody().write(body); // 文字のデータをブラウザに送ります。
            exchange.getResponseBody().close(); // 返事の送信を終えます。
        }); // 「/」への要求を受け取ったときの処理の登録を終えます。
        server.start(); // サーバーの待ち受けを始めます。
        System.out.println("サーバー起動: http://localhost:8080 （止めるときは Ctrl+C）"); // 起動したことと止め方をターミナルに表示します。
    } // 最初に実行される処理の終わりです。

    static void save() throws IOException { // 一覧を UTF-8 の CSV ファイルに保存します。
        List<String> lines = new ArrayList<>(); // Todo ごとに書き出す行を用意します。
        for (Todo todo : todos) { // 一覧の全項目を順に処理します。
            String title = todo.getTitle().replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A"); // 改行があっても 1 件を 1 行に収めます。
            if (title.contains(",") || title.contains("\"")) { // コンマか二重引用符を含むタイトルを確認します。
                title = "\"" + title.replace("\"", "\"\"") + "\""; // CSV の規則に従ってタイトルを囲みます。
            } // タイトルの引用処理を終えます。
            lines.add(todo.getId() + "," + (todo.isDone() ? "1" : "0") + "," + title); // 番号、完了状態、タイトルの順で 1 行にします。
        } // 全項目の変換を終えます。
        Path temp = Files.createTempFile(TODO_FILE.toAbsolutePath().getParent(), "todos-", ".tmp"); // 保存先と同じフォルダーに一時ファイルを作ります。
        try { // 書き込みが終わってから保存ファイルを置き換えます。
            Files.write(temp, lines, StandardCharsets.UTF_8); // 全行を UTF-8 で書き出します。
            Files.move(temp, TODO_FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); // 完成したファイルを保存先に移します。
        } finally { // 置き換えに失敗した場合にも後片付けします。
            Files.deleteIfExists(temp); // 残った一時ファイルを削除します。
        } // 一時ファイルの処理を終えます。
    } // 保存処理を終えます。

    static void load() throws IOException { // UTF-8 の CSV ファイルから一覧を復元します。
        List<String> lines; // 保存ファイルから読み取る行を保持します。
        try { // 保存ファイルの読み込みを試みます。
            lines = Files.readAllLines(TODO_FILE, StandardCharsets.UTF_8); // 保存された全行を UTF-8 で読み込みます。
        } catch (NoSuchFileException e) { // 保存ファイルがまだ存在しない場合を処理します。
            lines = List.of(); // 読み込む項目を 0 件とします。
        } // ファイルを読む処理を終えます。
        List<Todo> loaded = new ArrayList<>(); // 読み込んだ項目を一時的に保持します。
        int maxId = 0; // 読み込んだ中で最大の番号を覚えます。
        for (String line : lines) { // 保存された行を順に処理します。
            String[] fields = line.split(",", 3); // 最初の 2 個のコンマで番号、完了状態、タイトルを分けます。
            if (fields.length != 3 || (!fields[1].equals("0") && !fields[1].equals("1"))) { // 列数と完了状態を確認します。
                throw new IOException("todos.csv の形式が正しくありません。行番号 " + (loaded.size() + 1)); // 読み込めない行の位置を伝えます。
            } // 行の形式の確認を終えます。
            int id = Integer.parseInt(fields[0]); // 先頭の列を Todo の番号に戻します。
            String title = fields[2]; // 3 番目の列をタイトルとして取り出します。
            if (title.length() >= 2 && title.startsWith("\"") && title.endsWith("\"")) { // 引用符で囲まれたタイトルを確認します。
                title = title.substring(1, title.length() - 1).replace("\"\"", "\""); // 外側の引用符を外し、二重にした引用符を戻します。
            } // タイトルの引用処理を終えます。
            title = title.replace("%0D", "\r").replace("%0A", "\n").replace("%25", "%"); // 改行とパーセント記号を元に戻します。
            Todo todo = new Todo(id, title); // 番号とタイトルから Todo を作り直します。
            todo.setDone(fields[1].equals("1")); // 完了状態を元に戻します。
            loaded.add(todo); // 読み込んだ項目を一覧に加えます。
            maxId = Math.max(maxId, id); // これまでの最大番号を更新します。
        } // 全行の読み込みを終えます。
        todos = loaded; // 復元した一覧を使い始めます。
        nextId = (long) maxId + 1; // 最大番号の次を登録に使います。
    } // 読み込み処理を終えます。

    static class Todo { // ★変更 やること 1 件分をまとめます。
        private final int id; // ★変更 項目の番号です。作ったあとで変えません。
        private final String title; // ★変更 やることの内容です。作ったあとで変えません。
        private boolean done; // ★変更 終わったかどうかを覚えます。

        Todo(int id, String title) { // ★変更 new で作るときに、番号とタイトルを受け取ります。
            this.id = id; // ★変更 受け取った番号を、この Todo の番号にします。
            this.title = title; // ★変更 受け取ったタイトルを、この Todo のタイトルにします。
            this.done = false; // ★変更 作った時点では未完了にします。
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

        void setDone(boolean done) { // ★変更 完了状態を書き換えます。
            this.done = done; // ★変更 受け取った値を、この Todo の完了状態にします。
        } // ★変更
    } // ★変更 Todo の終わりです。
} // App の終わりです。
