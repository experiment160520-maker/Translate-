package app.kotobalens;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.widget.ImageView;
import java.io.IOException;
import java.io.InputStream;

/**
 * Stands in for a game during the screen-capture test. It belongs to the test app only and is
 * written in Java so that it needs nothing beyond Android itself.
 */
public class PageActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String name = getIntent().getStringExtra("page");
        try (InputStream input = getAssets().open(name == null ? "game.png" : name)) {
            ImageView view = new ImageView(this);
            view.setImageBitmap(BitmapFactory.decodeStream(input));
            setContentView(view);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
