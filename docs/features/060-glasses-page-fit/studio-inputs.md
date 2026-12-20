# MemoMind Studio inputs

Phone and plugin source `38baa30ffc89077d4fbee25b660cdfe08b342848`. Each JSON record below holds the exact `screen()` output for one page, in order within each case. Send `status` and `body` unchanged to both geometries. The line breaks in the bodies are intentional. These are inputs for calibration. They do not establish visible fit.

## Reproduce

Save the two snippets as `StudioInputs.java` and `screen.mjs` in a temporary directory `$B`. From the repo root, use Java 17 with `$CP` set to the compiled GitHub app classes, Android and watch stubs, JUnit 4, Hamcrest and JVM org.json as in the 056 harness. Check that JUnit reports one passing test.

```sh
javac -encoding UTF-8 -cp "$CP" -d "$B" "$B/StudioInputs.java"
java -cp "$B:$CP" org.junit.runner.JUnitCore app.buddy.assistant.StudioInputs > "$B/capture.txt"
tail -4 "$B/capture.txt"
node --input-type=module -e "$(cat "$B/screen.mjs")" < "$B/capture.txt" > "$B/pairs.json"
```

```java
package app.buddy.assistant;

import java.util.Locale;
import org.json.JSONObject;
import org.junit.Test;

public class StudioInputs {
    private void capture(String name, String text) throws Exception {
        Glasses.Look l = new Glasses.Look();
        l.replyAt = 1;
        l.reply = text;
        int count = Glasses.pages(text).size();
        for (int i = 0; i < count; i++) {
            l.page = i;
            Glasses.View w = Glasses.view(l, true, 1);
            System.out.println(new JSONObject().put("name", name).put("page", i + 1)
                    .put("state", w.state).put("text", w.text).put("v", w.v));
        }
    }

    @Test public void inputs() throws Exception {
        System.out.println(); // Separate the first JSON record from JUnit progress.
        String start = "Checkpoint one. Your phone should now be locked. ";
        capture("checkpoint", start.repeat(12).trim());
        capture("long", (start + "Checkpoint two. Read this sentence to the end and then tap once. "
                + "Checkpoint three. The next marker should appear exactly once. ").repeat(6).trim());
        for (String fill : new String[]{"W".repeat(24), "0123456789".repeat(2) + "0123", "界".repeat(12), "😀".repeat(12)}) {
            StringBuilder rows = new StringBuilder();
            for (int i = 1; i <= 14; i++) {
                rows.append(String.format(Locale.ROOT, "R%02d%sE%02d\n", i, fill, i));
                if (i == 8 || i == 14) capture("ruler-" + fill.substring(0, fill.offsetByCodePoints(0, 1)) + "-" + i,
                        rows.toString().trim());
            }
        }
        capture("digits60", "0123456789".repeat(6));
        capture("W60", "W".repeat(60));
        for (String c : new String[]{"W", "界", "😀"}) {
            int n = c.equals("W") ? 240 : 120;
            capture(c + n, c.repeat(n));
            capture(c + (n + 1), c.repeat(n + 1));
        }
    }
}
```

```js
import {screen} from './glasses/plugin/buddy.js';
import {readFileSync} from 'node:fs';
const rows = readFileSync(0, 'utf8').split('\n').filter(line => line.startsWith('{'));
console.log(JSON.stringify(rows.map(line => {
  const view = JSON.parse(line);
  const [status, body] = screen(view);
  return {name: view.name, page: view.page, status, body};
}), null, 2));
```

## Paginator comparison

For the same two synthetic inputs, fork.13 used the unchanged constants and methods from `git show f28e5d71:app/src/main/java/app/buddy/assistant/Glasses.java` (lines 39 and 549–593) in a temporary Java 17 JShell class. These are body lengths in code points and the first and last six characters of each body, before the count line. The JSON below gives the complete new pages.

| Input | fork.13 | 060 |
|---|---|---|
| checkpoint | 6 pages [97:Checkp…ocked., 97:Checkp…ocked., 97:Checkp…ocked., 97:Checkp…ocked., 97:Checkp…ocked., 97:Checkp…ocked.] | 4 pages [173:Checkp… phone, 168:should…ocked., 173:Checkp… phone, 70:should…ocked.] |
| long | 10 pages [103:Checkp…d then, 112:tap on…now be, 113:locked…should, 95:appear…d this, 116:senten…t one., 108:Your p…kpoint, 99:three.…ocked., 112:Checkp…appear, 112:exactl…nd and, 76:then t… once.] | 6 pages [191:Checkp…t one., 186:Your p… phone, 189:should…now be, 183:locked…ocked., 196:Checkp…. Read, 105:this s… once.] |


## Status and body pairs

```json
[
  {
    "name": "checkpoint",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/4 - click for more\nCheckpoint one. Your phone should now be locked. Checkpoint one. Your phone should now be locked. Checkpoint one. Your phone should now be locked. Checkpoint one. Your phone"
  },
  {
    "name": "checkpoint",
    "page": 2,
    "status": "Buddy: click for next page",
    "body": "2/4 - click for more\nshould now be locked. Checkpoint one. Your phone should now be locked. Checkpoint one. Your phone should now be locked. Checkpoint one. Your phone should now be locked."
  },
  {
    "name": "checkpoint",
    "page": 3,
    "status": "Buddy: click for next page",
    "body": "3/4 - click for more\nCheckpoint one. Your phone should now be locked. Checkpoint one. Your phone should now be locked. Checkpoint one. Your phone should now be locked. Checkpoint one. Your phone"
  },
  {
    "name": "checkpoint",
    "page": 4,
    "status": "Buddy",
    "body": "4/4 - end\nshould now be locked. Checkpoint one. Your phone should now be locked."
  },
  {
    "name": "long",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/6 - click for more\nCheckpoint one. Your phone should now be locked. Checkpoint two. Read this sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once. Checkpoint one."
  },
  {
    "name": "long",
    "page": 2,
    "status": "Buddy: click for next page",
    "body": "2/6 - click for more\nYour phone should now be locked. Checkpoint two. Read this sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once. Checkpoint one. Your phone"
  },
  {
    "name": "long",
    "page": 3,
    "status": "Buddy: click for next page",
    "body": "3/6 - click for more\nshould now be locked. Checkpoint two. Read this sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once. Checkpoint one. Your phone should now be"
  },
  {
    "name": "long",
    "page": 4,
    "status": "Buddy: click for next page",
    "body": "4/6 - click for more\nlocked. Checkpoint two. Read this sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once. Checkpoint one. Your phone should now be locked."
  },
  {
    "name": "long",
    "page": 5,
    "status": "Buddy: click for next page",
    "body": "5/6 - click for more\nCheckpoint two. Read this sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once. Checkpoint one. Your phone should now be locked. Checkpoint two. Read"
  },
  {
    "name": "long",
    "page": 6,
    "status": "Buddy",
    "body": "6/6 - end\nthis sentence to the end and then tap once. Checkpoint three. The next marker should appear exactly once."
  },
  {
    "name": "ruler-W-8",
    "page": 1,
    "status": "Buddy",
    "body": "R01WWWWWWWWWWWWWWWWWWWWWWWWE01\nR02WWWWWWWWWWWWWWWWWWWWWWWWE02\nR03WWWWWWWWWWWWWWWWWWWWWWWWE03\nR04WWWWWWWWWWWWWWWWWWWWWWWWE04\nR05WWWWWWWWWWWWWWWWWWWWWWWWE05\nR06WWWWWWWWWWWWWWWWWWWWWWWWE06\nR07WWWWWWWWWWWWWWWWWWWWWWWWE07\nR08WWWWWWWWWWWWWWWWWWWWWWWWE08"
  },
  {
    "name": "ruler-W-14",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\nR01WWWWWWWWWWWWWWWWWWWWWWWWE01\nR02WWWWWWWWWWWWWWWWWWWWWWWWE02\nR03WWWWWWWWWWWWWWWWWWWWWWWWE03\nR04WWWWWWWWWWWWWWWWWWWWWWWWE04\nR05WWWWWWWWWWWWWWWWWWWWWWWWE05\nR06WWWWWWWWWWWWWWWWWWWWWWWWE06\nR07WWWWWWWWWWWWWWWWWWWWWWWWE07"
  },
  {
    "name": "ruler-W-14",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\nR08WWWWWWWWWWWWWWWWWWWWWWWWE08\nR09WWWWWWWWWWWWWWWWWWWWWWWWE09\nR10WWWWWWWWWWWWWWWWWWWWWWWWE10\nR11WWWWWWWWWWWWWWWWWWWWWWWWE11\nR12WWWWWWWWWWWWWWWWWWWWWWWWE12\nR13WWWWWWWWWWWWWWWWWWWWWWWWE13\nR14WWWWWWWWWWWWWWWWWWWWWWWWE14"
  },
  {
    "name": "ruler-0-8",
    "page": 1,
    "status": "Buddy",
    "body": "R01012345678901234567890123E01\nR02012345678901234567890123E02\nR03012345678901234567890123E03\nR04012345678901234567890123E04\nR05012345678901234567890123E05\nR06012345678901234567890123E06\nR07012345678901234567890123E07\nR08012345678901234567890123E08"
  },
  {
    "name": "ruler-0-14",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\nR01012345678901234567890123E01\nR02012345678901234567890123E02\nR03012345678901234567890123E03\nR04012345678901234567890123E04\nR05012345678901234567890123E05\nR06012345678901234567890123E06\nR07012345678901234567890123E07"
  },
  {
    "name": "ruler-0-14",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\nR08012345678901234567890123E08\nR09012345678901234567890123E09\nR10012345678901234567890123E10\nR11012345678901234567890123E11\nR12012345678901234567890123E12\nR13012345678901234567890123E13\nR14012345678901234567890123E14"
  },
  {
    "name": "ruler-界-8",
    "page": 1,
    "status": "Buddy",
    "body": "R01界界界界界界界界界界界界E01\nR02界界界界界界界界界界界界E02\nR03界界界界界界界界界界界界E03\nR04界界界界界界界界界界界界E04\nR05界界界界界界界界界界界界E05\nR06界界界界界界界界界界界界E06\nR07界界界界界界界界界界界界E07\nR08界界界界界界界界界界界界E08"
  },
  {
    "name": "ruler-界-14",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\nR01界界界界界界界界界界界界E01\nR02界界界界界界界界界界界界E02\nR03界界界界界界界界界界界界E03\nR04界界界界界界界界界界界界E04\nR05界界界界界界界界界界界界E05\nR06界界界界界界界界界界界界E06\nR07界界界界界界界界界界界界E07"
  },
  {
    "name": "ruler-界-14",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\nR08界界界界界界界界界界界界E08\nR09界界界界界界界界界界界界E09\nR10界界界界界界界界界界界界E10\nR11界界界界界界界界界界界界E11\nR12界界界界界界界界界界界界E12\nR13界界界界界界界界界界界界E13\nR14界界界界界界界界界界界界E14"
  },
  {
    "name": "ruler-😀-8",
    "page": 1,
    "status": "Buddy",
    "body": "R01😀😀😀😀😀😀😀😀😀😀😀😀E01\nR02😀😀😀😀😀😀😀😀😀😀😀😀E02\nR03😀😀😀😀😀😀😀😀😀😀😀😀E03\nR04😀😀😀😀😀😀😀😀😀😀😀😀E04\nR05😀😀😀😀😀😀😀😀😀😀😀😀E05\nR06😀😀😀😀😀😀😀😀😀😀😀😀E06\nR07😀😀😀😀😀😀😀😀😀😀😀😀E07\nR08😀😀😀😀😀😀😀😀😀😀😀😀E08"
  },
  {
    "name": "ruler-😀-14",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\nR01😀😀😀😀😀😀😀😀😀😀😀😀E01\nR02😀😀😀😀😀😀😀😀😀😀😀😀E02\nR03😀😀😀😀😀😀😀😀😀😀😀😀E03\nR04😀😀😀😀😀😀😀😀😀😀😀😀E04\nR05😀😀😀😀😀😀😀😀😀😀😀😀E05\nR06😀😀😀😀😀😀😀😀😀😀😀😀E06\nR07😀😀😀😀😀😀😀😀😀😀😀😀E07"
  },
  {
    "name": "ruler-😀-14",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\nR08😀😀😀😀😀😀😀😀😀😀😀😀E08\nR09😀😀😀😀😀😀😀😀😀😀😀😀E09\nR10😀😀😀😀😀😀😀😀😀😀😀😀E10\nR11😀😀😀😀😀😀😀😀😀😀😀😀E11\nR12😀😀😀😀😀😀😀😀😀😀😀😀E12\nR13😀😀😀😀😀😀😀😀😀😀😀😀E13\nR14😀😀😀😀😀😀😀😀😀😀😀😀E14"
  },
  {
    "name": "digits60",
    "page": 1,
    "status": "Buddy",
    "body": "012345678901234567890123456789012345678901234567890123456789"
  },
  {
    "name": "W60",
    "page": 1,
    "status": "Buddy",
    "body": "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW"
  },
  {
    "name": "W240",
    "page": 1,
    "status": "Buddy",
    "body": "WWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW"
  },
  {
    "name": "W241",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\nWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW"
  },
  {
    "name": "W241",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\nWWWWWWWWWWWWWWWWWWWWWWWWWWWWWWW"
  },
  {
    "name": "界120",
    "page": 1,
    "status": "Buddy",
    "body": "界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界"
  },
  {
    "name": "界121",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\n界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界界"
  },
  {
    "name": "界121",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\n界界界界界界界界界界界界界界界界"
  },
  {
    "name": "😀120",
    "page": 1,
    "status": "Buddy",
    "body": "😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀"
  },
  {
    "name": "😀121",
    "page": 1,
    "status": "Buddy: click for next page",
    "body": "1/2 - click for more\n😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀"
  },
  {
    "name": "😀121",
    "page": 2,
    "status": "Buddy",
    "body": "2/2 - end\n😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀"
  }
]
```
