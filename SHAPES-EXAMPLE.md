# Shapes Example

This quickstart is written specifically for native Android apps that are written in Java and use [`Retrofit`](https://square.github.io/retrofit/) for making the API calls that you wish to protect with Approov. This quickstart provides a step-by-step example of integrating Approov into an app using a simple `Shapes` example that shows a geometric shape based on a request to an API backend that can be protected with Approov.

## WHAT YOU WILL NEED
* Access to a trial or paid Approov account
* The `approov` command line tool [installed](https://approov.io/docs/latest/approov-installation/) with access to your account
* [Android Studio](https://developer.android.com/studio) installed (Meerkat 2024.3.1 or later, which the project's Android Gradle plugin 8.9.0 needs)
* The contents of this repo

## RUN THE SHAPES APP WITHOUT APPROOV

Open the project in the `shapes-app` folder using `File->Open` in Android Studio. Run the app as follows:

![Run App](readme-images/run-app.png)

You will see the Shapes app:

<p>
    <img src="readme-images/app-startup.png" width="256" title="Shapes App Startup">
</p>

The protection meter at the top shows which checks the shapes endpoint makes. It follows the `@GET` path of `getShape` in `ShapesService.java`, so it changes as you work through this guide.

Tap `Say hello` and you should see this:

<p>
    <img src="readme-images/hello-okay.png" width="256" title="Hello Okay">
</p>

This checks the connection by calling `https://shapes.approov.io/hello`. Now tap `Get shape` and you will see this (or a different shape):

<p>
    <img src="readme-images/shapes-good.png" width="256" title="Shapes Good">
</p>

This calls `https://shapes.approov.io/v1/shapes` to get the name of a random shape. This endpoint is protected with an API key that is built into the code, and therefore can be easily extracted from the app.

When a request fails, the card under the shape says why and what to check. Every result is also logged in `logcat` under the `Shapes` tag, as one line such as `Shapes GET /v3/shapes 400 token_missing <request ID>`. Include that line when you contact Approov support.

Every request also sends the header `X-Approov-Quickstart: quickstart-android-java-retrofit`, so the Shapes API can count how many developers reach each step of this quickstart.

The subsequent steps of this guide show you how to provide better protection, either using an Approov Token or by migrating the API key to become an Approov managed secret.

## ADD THE APPROOV DEPENDENCY

The Approov integration is available via Maven. This allows inclusion into the project by simply specifying a dependency in the `build.gradle` files for the app.
Add the `approov-service-retrofit` dependency to the `dependencies` block of `app/build.gradle`, for example after `implementation libs.converter.gson` (line 56):

```
implementation("io.approov:service.retrofit:3.7.1")
```

Make sure you do a Gradle sync (by selecting `Sync Now` in the banner at the top of the modified `build.gradle` file) after making these changes.

Note that `approov-service-retrofit` is actually an open source wrapper layer that allows you to easily use Approov with `Retrofit`. This has a further dependency to the closed source Approov SDK itself.

## ENSURE THE SHAPES API IS ADDED

In order for Approov tokens to be generated for `shapes.approov.io` it is necessary to inform Approov about it:
```
approov api -add shapes.approov.io
```
Tokens for this domain will be automatically signed with the specific secret for this domain, rather than the normal one for your account.

## MODIFY THE APP TO USE APPROOV

The app code is in `shapes-app/app/src/main/java/io/approov/shapes/java_retrofit`. Uncomment the Approov import (line 23) and the Approov initialization (line 34) in `ShapesApp.java`:

```java
import io.approov.service.retrofit.ApproovService;
...
        ApproovService.initialize(getApplicationContext(), "<enter-your-config-string-here>");
```

This initializes Approov when the app is first created. The Approov SDK needs a configuration string to identify the account associated with the app. It will have been provided in the Approov onboarding email (it will be something like `#123456#K/XPlLtfcwnWkzv99Wj5VmAxo4CrU267J1KlQyoz8Qo=`). Copy this into `ShapesApp.java`, replacing the text `<enter-your-config-string-here>`.

Next we need to use Approov when we create the Retrofit instance that accesses shapes. In `ShapesClientInstance.java`, uncomment the `ApproovService` import (line 24). Then comment out the block that builds a plain `Retrofit` instance (lines 30 to 39) and uncomment the block that gets the instance from `ApproovService` (lines 42 to 54, removing the `/*` and `*/`):

```java
    // *** UNCOMMENT THE LINES BELOW FOR APPROOV ***
    private static Retrofit.Builder retrofitBuilder;
    public static Retrofit getRetrofitInstance() {
        if (retrofitBuilder == null) {
            retrofitBuilder = new retrofit2.Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .addConverterFactory(GsonConverterFactory.create());
        }

        // *** UNCOMMENT THE LINE BELOW FOR APPROOV USING SECRETS PROTECTION ***
        //ApproovService.addSubstitutionHeader("Api-Key", null);

        return ApproovService.getRetrofit(retrofitBuilder);
    }
```

Instead of constructing the `Retrofit` object lazily here we construct the builder for it instead and provide that to the `ApproovService`. It maintains a cache of `Retrofit` objects constructed with different builders. Thus there may be many retrofit construction classes in your app (likely with different base URLs) that can all use the same underlying `ApproovService` singleton.

The `ApproovService` constructs a custom `OkHttpClient` that adds the `Approov-Token` header and also applies pinning for the connections to ensure that no Man-in-the-Middle can eavesdrop on any communication being made.

You should also edit `ShapesService.java` to change to the `https://shapes.approov.io/v3/shapes/` endpoint that checks Approov tokens (as well as the API key built into the app). Comment out the `/v1/shapes` line (line 30) and uncomment the `/v3/shapes` line (line 32), so that `getShape` has exactly one `@GET`:

```java
    // *** COMMENT THE LINES BELOW WHEN USING APPROOV WITH API PROTECTION ***
    //@GET("/v1/shapes")
    // *** UNCOMMENT THE LINES BELOW WHEN USING APPROOV WITH API PROTECTION ***
    @GET("/v3/shapes")
```

The protection meter now shows both the API key and Approov checks.

## ADD YOUR SIGNING CERTIFICATE TO APPROOV

In order for Approov to recognize the app as being valid, the local certificate used to sign the app needs to be added to Approov. The following assumes it is in PKCS12 format:

```
approov appsigncert -add ~/.android/debug.keystore -storePassword android -autoReg
```

This ensures that any app signed with the certificate used on your development machine will be recognized by Approov. See [Android App Signing Certificates](https://approov.io/docs/latest/approov-usage-documentation/#android-app-signing-certificates) if your keystore format is not recognized or if you have any issues adding the certificate.

> **IMPORTANT:** The addition takes up to 30 seconds to propagate across the Approov Cloud Infrastructure so don't try to run the app again before this time has elapsed.

## SHAPES APP WITH APPROOV API PROTECTION

Run the app and tap `Get shape`. You should now see a shape, with the API key and Approov segments of the protection meter filled.

This means that the app is getting a validly signed Approov token to present to the shapes endpoint.

> **NOTE:** Running the app on an emulator will not provide valid Approov tokens. You will need to always pass the device (see below).

## WHAT IF I DON'T GET SHAPES

If you don't get a valid shape, the card under the stage says why the request was rejected and what to check. For example, this is a request that reached the v3 endpoint without an Approov token:

<p>
    <img src="readme-images/shapes-token-missing.png" width="256" title="Shapes Token Missing">
</p>

Tap the copy button to copy the request ID, and include it if you contact Approov support. If Approov stopped the request before it was sent, the card says "Not sent" and shows the reason, such as a rejection with its ARC.

There are some things you can try. Remember this may be because the device you are using has some characteristics that cause rejection for the currently set [Security Policy](https://approov.io/docs/latest/approov-usage-documentation/#security-policies) on your account:

* Ensure that the version of the app you are running is signed with the correct certificate.
* If you are running the app from a debugger then valid tokens are not issued.
* Look at the [`logcat`](https://developer.android.com/studio/command-line/logcat) output from the device. Information about any Approov token fetched or an error is output at the `DEBUG` level. You can easily [check](https://approov.io/docs/latest/approov-usage-documentation/#loggable-tokens) the validity and find out any reason for a failure.
* Use `approov metrics` to see [Live Metrics](https://approov.io/docs/latest/approov-usage-documentation/#metrics-graphs) of the cause of failure.
* You can use a debugger or emulator and get valid Approov tokens on a specific device by ensuring you are [forcing a device ID to pass](https://approov.io/docs/latest/approov-usage-documentation/#forcing-a-device-id-to-pass). As a shortcut, you can use the `latest` as discussed so that the `device ID` doesn't need to be extracted from the logs or an Approov token.
* Also, you can use a debugger or Android emulator and get valid Approov tokens on any device if you [mark the signing certificate as being for development](https://approov.io/docs/latest/approov-usage-documentation/#development-app-signing-certificates).

## SHAPES APP WITH INSTALLATION MESSAGE SIGNING

This section shows how to add message signing as an additional layer of protection in addition to an Approov token.

The v5 endpoint checks the installation message signature only. If your app also sends an account message signature, the endpoint accepts it but does not check it. Account signatures use a secret that is private to your Approov account, and the Shapes server is shared by every account. A request that carries only an account signature is rejected.

1. Edit `ShapesService.java` to change to the `https://shapes.approov.io/v5/shapes/` endpoint. Comment out the `/v3/shapes` line (line 32) and uncomment the `/v5/shapes` line (line 34). The v5 endpoint performs a message signature check in addition to the Approov token check.

```java
    // *** UNCOMMENT THE LINES BELOW WHEN USING APPROOV WITH API PROTECTION ***
    //@GET("/v3/shapes")
    // *** UNCOMMENT THE LINES BELOW WHEN USING APPROOV WITH INSTALLATION MESSAGE SIGNING ***
    @GET("/v5/shapes")
```

2. Uncomment the message signing import (line 26) and setup code (lines 37 to 39) in `ShapesApp.java`. This installs a service mutator in the `ApproovService` which adds the message signature to the request automatically. It must come after `ApproovService.initialize`.

```java
import io.approov.service.retrofit.ApproovDefaultMessageSigning;
...
        ApproovService.setServiceMutator(
            new ApproovDefaultMessageSigning().setDefaultFactory(
                ApproovDefaultMessageSigning.generateDefaultSignatureParametersFactory()));
```

3. Configure Approov to add the public message signing key to the approov token. This key is used by the v5 endpoint to perform its message signature check.

```
approov policy -setInstallPubKey on
```

4. Build and run the app again and tap `Get shape`. You should see a shape, and all three segments of the protection meter filled: API key, Approov and Signature.

This indicates that in addition to the app obtaining a validly signed Approov token, the message also has a valid signature. The v5 endpoint reports which signature it checked, and the meter fills the Signature segment only when the endpoint says the install signature was valid. If message signing is off for your account, you still get a shape, and the meter says that the requests are not signed.

## SHAPES APP WITH SECRETS PROTECTION

This section provides an illustration of an alternative option for Approov protection if you are not able to modify the backend to add an Approov Token check.

Firstly, revert any previous change to `ShapesService.java`, so that `getShape` uses `@GET("/v1/shapes")` (line 30) with the other two `@GET` lines commented out. This endpoint simply checks for an API key.

Next, change the value of `shapes_api_key` in `shapes-app/app/src/main/res/values/strings.xml` (line 3) to `shapes_api_key_placeholder`. This removes the actual API key from the code:

```xml
    <string name="shapes_api_key">shapes_api_key_placeholder</string>
```

You must inform Approov that it should map `shapes_api_key_placeholder` to `yXClypapWNHIifHUWmBIyPFAm` (the actual API key) in requests as follows:

```
approov secstrings -addKey shapes_api_key_placeholder -predefinedValue yXClypapWNHIifHUWmBIyPFAm
```

> Note that this command requires an [admin role](https://approov.io/docs/latest/approov-usage-documentation/#account-access-roles).

Next we need to inform Approov that it needs to substitute the placeholder value for the real API key on the `Api-Key` header. Only a single line of code needs to be uncommented in `ShapesClientInstance.java` (line 51):

```java
        // *** UNCOMMENT THE LINE BELOW FOR APPROOV USING SECRETS PROTECTION ***
        ApproovService.addSubstitutionHeader("Api-Key", null);
```

Build and run the app again and tap `Get shape`. You should now see this (or another shape):

<p>
    <img src="readme-images/shapes-good.png" width="256" title="Shapes Good">
</p>

This means that the app is able to access the API key, even though it is no longer embedded in the app configuration, and provide it to the shapes request.
