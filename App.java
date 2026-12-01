import com.sun.net.httpserver.HttpServer; // Webページの要求を受け取って返事をする仕組みを使います。
import java.net.InetSocketAddress; // 待ち受けに使う番号を指定するために使います。
import java.net.URLDecoder; // URL用に変換された文字を元に戻すために使います。
import java.nio.charset.StandardCharsets; // 文字の読み取り方に UTF-8 を指定するために使います。
import java.util.ArrayList; // 項目を追加できる一覧を作るために使います。
import java.util.List; // 項目を順番に並べる一覧を扱うために使います。
public class App { // プログラムをまとめる App という入れ物を作ります。
    public static void main(String[] args) throws Exception { // ここから実行し、問題が起きたら呼び出し元に伝えます。
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0); // 8080 番で待ち受けるサーバーを用意します。
        server.createContext("/", exchange -> { // 「/」への要求を受け取ったとき、ここに書いた処理を実行します。
            String path = exchange.getRequestURI().getPath(); // アクセス先のパス（住所の /hello などの部分）を取り出します。
            String message;
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8"); // 普通の文字だけの返事で、文字の読み取り方は UTF-8 だと伝えます。
            if (path.equals("/hello")) { // パスが「/hello」と同じかを比べます。
                String query = exchange.getRequestURI().getRawQuery(); // URLの「?」の後ろにある文字を取り出します。
                System.out.println("query = " + query);
                String name;
                if (query == null || query.equals("name=")) { // 「?」の後ろの情報がないか、名前が空ならゲストにします。
                    name = "ゲスト";
                } else {
                    name = query.substring(5); // 先頭の「name=」の5文字を飛ばして名前を取り出します。
                    name = URLDecoder.decode(name, StandardCharsets.UTF_8); // 「%」を使って表された文字を元に戻します。
                }
                message = "こんにちは、" + name + "さん！"; // 名前と前後の文字をつなげて返事を作ります。
            } else if (path.equals("/todos")) { // アクセス先が「/todos」なら、買い物の一覧を作ります。
                List<String> todos = new ArrayList<>(); // 文字を入れる空の一覧を作ります。
                todos.add("牛乳を買う"); // 一覧に牛乳の項目を追加します。
                todos.add("卵を買う"); // 一覧に卵の項目を追加します。
                todos.add("パンを買う"); // 一覧にパンの項目を追加します。
                todos.add("ノートを買う");
                String html = "<ul>"; // HTML（ページの表示を指定する書き方）で、箇条書きを始めます。
                for (String todo : todos) { // 一覧から項目を順番に1件ずつ取り出します。
                    html += "<li>" + todo + "</li>"; // 取り出した項目を箇条書きに1件追加します。
                } // すべての項目を追加したら、繰り返しを終えます。
                html += "</ul>"; // 箇条書きを閉じます。
                message = html; // 組み立てた箇条書きを返事の中身にします。
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8"); // HTML の返事で、文字の読み取り方は UTF-8 だと伝えます。
            } else if (path.equals("/bye")) {
                message = "さようなら！";
            } else if (path.equals("/study")) {
                message = "勉強がんばれ！";
            } else {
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
} // App の終わりです。
