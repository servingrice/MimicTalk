package jp.local.probe;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

// Keep the launcher component stable and internal conversation intents private.
public class Main extends Activity {
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        startActivity(new Intent(this,Talk.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
