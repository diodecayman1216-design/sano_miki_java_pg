import com.sun.net.httpserver.HttpServer; // Webページの要求を受け取って返事をする仕組みを使います。
import java.net.InetSocketAddress; // 待ち受けに使う番号を指定するために使います。
import java.net.URLDecoder; // URL用に変換された文字を元に戻すために使います。
import java.nio.charset.StandardCharsets; // 文字の読み取り方に UTF-8 を指定するために使います。
import java.util.ArrayList; // 項目を追加できる一覧を作るために使います。
import java.util.List; // 項目を順番に並べる一覧を扱うために使います。
public class App { // プログラムをまとめる App という入れ物を作ります。
    static List<Todo> todos = new ArrayList<>(); // ★変更 やることを順番に入れる一覧です。
    static int nextId = 1; // ★変更 次の Todo に付ける番号です。

    public static void main(String[] args) throws Exception { // ここから実行し、問題が起きたら呼び出し元に伝えます。
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0); // 8080 番で待ち受けるサーバーを用意します。
        todos.add(new Todo(nextId++, "牛乳を買う")); // ★変更 1 件目を追加し、次の番号を 2 にします。
        Todo egg = new Todo(nextId++, "卵を買う"); // ★変更 2 件目を作り、次の番号を 3 にします。
        egg.setDone(false); // ★変更 卵を買う項目を完了にします。
        todos.add(egg); // ★変更 卵を買う項目を一覧に追加します。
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
                    todos.add(new Todo(nextId, title)); // ★変更 番号とタイトルを渡して Todo を作り、一覧に追加します。
                    nextId++; // ★変更 次に付ける番号を 1 増やします。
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
                            if (todo.getId() == id) { // ★追加 同じ番号か確かめます。
                                todo.setDone(true); // ★追加 番号が合った項目を完了にします。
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
                        todos.removeIf(todo -> todo.getId() == id); // ★追加 番号が合った項目を一覧から取り除きます。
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
