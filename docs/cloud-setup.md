# Setting up Cloud delivery

Cloud delivery is optional. Without it, Crisp Status works as before: you share the file to WhatsApp
and pick **My status**.

With it, the app sends the optimized video to **your own WhatsApp** through Meta's official
**WhatsApp Cloud API**, from a free test number. The WhatsApp app on your phone then doesn't compress
it again. You forward the received video to My status.

You do the setup once, on a computer or phone browser. The Meta app part takes about 20 minutes,
but Meta also has business requirements (step 5) that can take days, and it may not allow a purely
personal setup at all. Until it works, normal sharing and the Quality lab are the way to go.

> **Don't register the test number yourself.** Meta registers test numbers automatically. Calling
> the `/register` endpoint, or setting a two-step verification PIN on the test number, can lock the
> account (error 131031).

## 1. Create a Meta app with WhatsApp

1. Go to [developers.facebook.com](https://developers.facebook.com), log in with Facebook and
   register as a developer if asked.
2. **My Apps → Create app**. Pick the WhatsApp option (for example *Connect with customers through
   WhatsApp*). If Meta asks for a business portfolio, create one with any name.
3. Open the app. In the left menu, go to **WhatsApp → API Setup**.

## 2. Copy the test number's details

On **API Setup**, Meta shows a free test number in the **From** field.

- Copy the **Phone number ID** (a long number under the test number). It is not the WhatsApp
  Business Account ID.
- Write down the **test number** itself, for example `+1 555 …`. The app calls it your
  *Status number*: the videos come from it.

## 3. Add your own number as a recipient

Still on API Setup, in the **To** field: **Manage phone number list → Add phone number**. Enter your
own WhatsApp number and type in the code that WhatsApp sends you.

A test number can send to at most 5 numbers you add here.

## 4. Create a permanent access token

The token shown on API Setup expires after about 24 hours. It's fine for a quick first test, but
you need a permanent one:

1. Go to [business.facebook.com](https://business.facebook.com) → **Settings** (Business settings)
   → **Users → System users → Add**. Give it any name and the **Admin** role.
2. Select the system user → **Assign assets** → **Apps** → your app → **Full control**. Also assign
   your **WhatsApp account** with full control.
3. **Generate new token** → pick your app → expiry **Never** → tick
   `whatsapp_business_messaging` and `whatsapp_business_management` → **Generate**.
4. Copy the token. Meta shows it only once.

## 5. Meet Meta's business requirements

Found during real setup (Dec 2026): Meta's health check blocked sending, even from the test number,
until the business portfolio had all of these:

1. **A complete business profile:** Legal name, Country and Website. In
   [business.facebook.com](https://business.facebook.com) → **Settings → Business info**.
2. **Business verification:** Business settings → **Security Center → Start verification**. Meta
   asks for documents that prove the business exists and can take several days.
3. **A valid payment method on the WhatsApp account:** WhatsApp Manager → **Payment methods** (or
   **Billing**). Add a card even if you expect to stay within the free messages.

The app's **Test connection** asks Meta's health check first and shows Meta's exact text for each
missing item, so you can see what's still blocking.

## 6. Enter it in the app

1. In Crisp Status: **Settings → Set up Cloud delivery (optional)**.
2. Fill in **Phone number ID**, **Access token**, **Status number** (the test number) and **Your
   WhatsApp number**, both numbers with `+` and the country code. Tap **Save**.
3. Tap **Activate**. WhatsApp opens the chat with your Status number with `Start` typed in. Send it.
   This opens a 24-hour window in which the test number may send to you.
4. Go back to the app and tap **Test connection**. The app first asks Meta's health check:
   - **Blocked:** the app lists every blocked item in Meta's words (see step 5). No test message is
     sent and Cloud delivery stays off. Fix the items and test again.
   - **Available** (or limited): the app sends "Crisp Status connected" and shows *Request accepted
     by Meta. Check WhatsApp.* Meta accepting a message doesn't prove it arrives.
5. When the message arrives in the chat, tap **Yes, it arrived**. Only then does Cloud delivery turn
   on. Nothing within a minute? Tap **Activate**, send the message, and test again.

## Using it

1. Optimize a video as usual. With Cloud delivery on, the Video screen starts in **Split into parts
   → 30 s**, because each part may be at most 16 MB and 30 s parts get the most bitrate.
2. On the Result screen, tap **Send via Cloud**. The app checks Meta's health status (at most every
   10 minutes), then the parts upload and arrive in the chat in order.
3. Tap **Open chat**, long-press the video (for several parts, tap the others too, in order) →
   **Forward → My status**.
4. Don't crop, trim, draw or add music in WhatsApp before posting. Any edit compresses it again.

If nothing has arrived after a minute, tap **Activate**, send the message, and send again. The API
can accept a message and still fail to deliver it later, and without a webhook the app can't see that.

## Keep the token safe

- The token is stored only on your phone, encrypted with a key in the Android Keystore. It never goes
  into the code, the Git repo, CI, logs or crash reports.
- **Don't share the APK or your phone's app data after entering the token.** Anyone with the token
  can send messages from your test number.
- If the token leaks: in Business settings → System users, revoke the token, generate a new one and
  enter it in Cloud settings.

## Costs and limits (checked Dec 2026, may change)

- The test number itself is free, but Meta blocked sending until the business requirements in
  step 5 were met, including a payment method on the WhatsApp account.
- Messages the test number sends inside the 24-hour window are "service" messages. Since 1 Oct 2026
  Meta gives 1,000 free per business number per month, then charges per message. Personal use stays
  far below that.
- While the Meta app is in development mode, only the numbers on the recipient list (max 5) can
  receive messages. That's fine for personal use.
- Media: MP4 video with H.264 and AAC up to **16 MB**, JPEG images up to **5 MB**. The app keeps
  its outputs inside these limits once Cloud delivery is on.

## When something goes wrong

The app shows a plain message and a **Copy details** button. Paste the details to Claude if the
message doesn't help.

| Code | What it means | What to do |
|---|---|---|
| 131047 | More than 24 hours since your last message to the Status number | Tap **Open chat**, send any message, try again |
| 190 or HTTP 401 | Token wrong or expired | Make a new token (step 4) and enter it in Cloud settings |
| 131030 | Your number isn't on the recipient list | Add it on API Setup (step 3) |
| 131031 | Meta locked the business account | WhatsApp Manager → Account overview → request a review. Normal sharing still works |
| 133010 | The number isn't registered on the Cloud API | Check the test number on API Setup. Don't call `/register` on a test number |
| 10 or 200 | The token lacks permissions | Make a token with `whatsapp_business_messaging` (step 4) |
| 100 / 33 | Meta can't find the Phone number ID | Copy it again from API Setup (step 2) |
| "Meta is blocking sending" | The health check found blocked items | Fix each item the app lists (step 5), then test again |
| Others | Usually a media or format problem | The app shows Meta's own message |
