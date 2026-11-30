import java.util.ArrayList; // 項目を追加できるリストの実装（具体的な作り）を使えるようにする。
import java.util.List; // 項目を順番に並べるリストを使えるようにする。
public class Main { // クラス（データや処理をまとめる枠）に Main という名前を付ける。
    static class Todo { // やること1件分のデータと処理をまとめる。
        String title; // String は文字列（文字の並び）を表す型（データの種類）。
        boolean done; // boolean は true（済み）か false（未完了）を表す型。
        Todo(String title, boolean done) { // コンストラクター（新しい Todo の最初の設定をする処理）。
            this.title = title; // this.title は、いま作っている Todo 自身のタイトル欄。
            this.done = done; // いま作っている Todo の完了状態を設定する。
        } // 最初の設定はここまで。
        String toItem() { // メソッド（名前の付いた処理）で、Todo を1行の文字列に変える。
            if (done) { // if は条件分け。done が true のときに以下を実行する。
                return "<li>[OK] " + title + "</li>"; // return は結果を返す。+ で文字列をつなぐ。
            } // 済みの場合の処理はここまで。
            return "<li>" + title + "</li>"; // 未完了の場合はタイトルだけを <li> と </li> で囲んで返す。
        } // toItem の処理はここまで。
    } // Todo の定義（どんなデータと処理を持つか）はここまで。
    public static void main(String[] args) { // main はプログラムを実行すると最初に呼ばれる処理。
        List<Todo> todos = new ArrayList<>(); // Todo を順番に入れられる空のリストを作る。
        todos.add(new Todo("牛乳を買う", false)); // new で未完了の Todo を作り、add でリストに追加する。
        todos.add(new Todo("ゴミを出す", true)); // 済みの Todo を作り、リストの末尾に追加する。
        todos.add(new Todo(("ハローワーク行く"), false));
        for (Todo todo : todos) { // for は繰り返し。リストから Todo を1件ずつ取り出す。
            System.out.println(todo.toItem()); // 取り出した Todo を文字列に変え、ターミナル（文字で操作する画面）に1行表示する。
        } // 繰り返しはここまで。
    } // main の処理はここまで。
} // Main の定義はここまで。
