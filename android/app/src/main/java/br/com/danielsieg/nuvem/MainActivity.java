package br.com.danielsieg.nuvem;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final String SITE_URL = "https://daniel1sieg-ops.github.io/nuvem-pessoal/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(SITE_URL));
        browserIntent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            startActivity(browserIntent);
        } catch (ActivityNotFoundException exception) {
            Toast.makeText(this, "Nenhum navegador disponível para abrir a Nuvem.", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
