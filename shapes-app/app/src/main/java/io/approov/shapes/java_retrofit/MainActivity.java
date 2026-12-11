//
// MIT License
//
// Copyright (c) 2016-present, Approov Ltd.
//
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files
// (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge,
// publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so,
// subject to the following conditions:
//
// The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
// MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR
// ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH
// THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

package io.approov.shapes.java_retrofit;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.Bundle;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class MainActivity extends Activity implements ShapesRequest.Receiver {
    // Tells the Shapes API which quickstart sent the request
    private static final String QUICKSTART_HEADER = "X-Approov-Quickstart";
    private static final String QUICKSTART_ID = "quickstart-android-java-retrofit";

    private static final String STATE_OUTCOME = "outcome";
    private static final String STATE_INSTALL_SIGNATURE = "installSignature";

    // the one request in flight, kept outside the activity; while it runs, taps on both buttons are ignored
    private final ShapesRequest requests = ShapesRequest.shared();
    private ShapesScreen screen;

    // the last result, and message_signature.install from the last shape response, for the protection meter
    private Outcome lastOutcome;
    private String installSignature;

    @Override
    @SuppressWarnings("deprecation") // getSerializable, the only form on Android 12 and older
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // phones are portrait only; tablets turn freely
        if (getResources().getConfiguration().smallestScreenWidthDp < 600) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        setContentView(R.layout.activity_main);
        screen = new ShapesScreen(this, this::sayHello, this::getShape);

        // after a rotation or a switch to dark mode, show the last result again
        if (savedInstanceState != null) {
            lastOutcome = (Outcome) savedInstanceState.getSerializable(STATE_OUTCOME);
            installSignature = savedInstanceState.getString(STATE_INSTALL_SIGNATURE);
        }
        if (lastOutcome != null) screen.showOutcome(lastOutcome, false);
        requests.attach(this);
        showProtection();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable(STATE_OUTCOME, lastOutcome);
        outState.putString(STATE_INSTALL_SIGNATURE, installSignature);
    }

    @Override
    protected void onDestroy() {
        requests.detach(this);
        super.onDestroy();
    }

    // handle the hello connection check
    private void sayHello() {
        if (requests.isBusy()) return;
        requests.start(shapesService().hello(headers()), true);
    }

    // handle getting shapes
    private void getShape() {
        if (requests.isBusy()) return;
        requests.start(shapesService().getShape(headers()), false);
    }

    // The Retrofit service from ShapesClientInstance, with a 15 second timeout on every request
    private ShapesService shapesService() {
        return ShapesRequest.withTimeout(ShapesClientInstance.getRetrofitInstance()).create(ShapesService.class);
    }

    // The API key and the quickstart header, sent with both requests
    private Map<String, String> headers() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Api-Key", getResources().getString(R.string.shapes_api_key));
        headers.put(QUICKSTART_HEADER, QUICKSTART_ID);
        return headers;
    }

    @Override
    public void showLoading(boolean hello, String path) {
        screen.showLoading(hello, path);
    }

    @Override
    public void showResult(String path, Outcome outcome) {
        lastOutcome = outcome;
        // a shape response says whether the API checked a message signature; a rejection leaves the meter as it was
        if (outcome.isShape) installSignature = outcome.installSignature;
        screen.showOutcome(outcome, true);
        showProtection();
    }

    // The protection meter follows the @GET path of getShape in ShapesService.java. Retrofit builds the request
    // without sending it, so this reads the path the next shape request will use.
    private void showProtection() {
        ShapesService service = ShapesClientInstance.getRetrofitInstance().create(ShapesService.class);
        String path = Outcome.pathOf(service.getShape(Collections.emptyMap()).request().url().toString());
        screen.showProtection(path, Protection.of(path, installSignature));
    }
}
