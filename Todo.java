public class Todo { 
 public static void main(String[] args) {
        String[] titles = {"牛乳を買う", "", "本を読む"};
        boolean[] dones = {false, false, true};

        for (int i = 0; i < titles.length; i++) {
            if (titles[i].isEmpty()) {
                continue;
            }

            String title = titles[i];

            if (dones[i]) {
                title = "✓ " + title;
            }

            String html = "<li>" + title + "</li>";
            System.out.println(html);
        }
    }
}
