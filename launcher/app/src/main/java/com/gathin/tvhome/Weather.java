package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Weather for the header line after the date: an Open-Meteo forecast fetched in the background and cached
 * in SharedPreferences, so the line still shows the last reading offline. The location is either the city
 * picked in Launcher settings ("name|lat|lon") or located automatically from the public IP: pconline's
 * reply (GBK-encoded) names the city, which the built-in city table below turns into coordinates; ipinfo
 * is the fallback. Nothing here runs unless config.json says weather, or the Weather row is switched on.
 */
final class Weather {
    interface Callback {
        void onWeather(String text, int icon);
    }

    private static final String PREFS = "weather_cache";
    private static final String K_TEXT = "text", K_ICON = "icon", K_CITY = "city",
            K_FETCHED = "fetched_at", K_TRIED = "last_try", K_FOR = "city_setting";
    /** A reading is fresh for 30 minutes; after a failed try, wait 5 minutes before the next one. */
    static final long MAX_AGE_MS = 30 * 60 * 1000L;
    private static final long RETRY_MS = 5 * 60 * 1000L;
    private static final int TIMEOUT_MS = 8000;

    static final int ICON_SUN = 1, ICON_PARTLY = 2, ICON_CLOUD = 3, ICON_FOG = 4,
            ICON_RAIN = 5, ICON_SNOW = 6, ICON_THUNDER = 7;

    private Weather() {}

    static int iconRes(int icon) {
        switch (icon) {
            case ICON_PARTLY: return R.drawable.ic_weather_partly;
            case ICON_CLOUD: return R.drawable.ic_weather_cloud;
            case ICON_FOG: return R.drawable.ic_weather_fog;
            case ICON_RAIN: return R.drawable.ic_weather_rain;
            case ICON_SNOW: return R.drawable.ic_weather_snow;
            case ICON_THUNDER: return R.drawable.ic_weather_thunder;
            default: return R.drawable.ic_weather_sun;
        }
    }

    /** Open-Meteo WMO weather code to one of the ICON_* drawings. */
    static int iconFor(int code) {
        if (code == 0) return ICON_SUN;
        if (code == 1) return ICON_PARTLY;
        if (code == 2 || code == 3) return ICON_CLOUD;
        if (code == 45 || code == 48) return ICON_FOG;
        if (code >= 51 && code <= 67) return ICON_RAIN;
        if (code >= 71 && code <= 77) return ICON_SNOW;
        if (code >= 80 && code <= 82) return ICON_RAIN;
        if (code == 85 || code == 86) return ICON_SNOW;
        if (code >= 95) return ICON_THUNDER;
        return ICON_SUN;
    }

    /** "6℃ 3~10℃" of the last fetch, or "" without one. */
    static String cached(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_TEXT, "");
    }

    static int cachedIcon(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(K_ICON, ICON_SUN);
    }

    /** City name the last reading was made for, or "". */
    static String cachedCity(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_CITY, "");
    }

    /** True when the reading is missing or old for this city choice, and the last try is not too recent. */
    static boolean due(Context ctx, String citySetting, long now) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = citySetting == null ? "" : citySetting;
        if (!key.equals(p.getString(K_FOR, ""))) return true;
        long fetched = p.getLong(K_FETCHED, 0);
        if (fetched > 0 && now >= fetched && now - fetched < MAX_AGE_MS) return false;
        return now - p.getLong(K_TRIED, 0) >= RETRY_MS;
    }

    private static boolean running;

    /** Fetches in the background and calls back on the main thread; a failure keeps the old reading. */
    static void refresh(Context ctx, String citySetting, Callback cb) {
        synchronized (Weather.class) {
            if (running) return;
            running = true;
        }
        final Context app = ctx.getApplicationContext();
        final String key = citySetting == null ? "" : citySetting;
        Thread t = new Thread(() -> {
            SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long now = System.currentTimeMillis();
            String text = null;
            int icon = ICON_SUN;
            try {
                String[] place = place(key);   // {name, lat, lon}
                JSONObject f = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=" + place[1]
                        + "&longitude=" + place[2]
                        + "&current=temperature_2m,weather_code"
                        + "&daily=temperature_2m_max,temperature_2m_min,weather_code"
                        + "&timezone=auto&forecast_days=1", StandardCharsets.UTF_8));
                JSONObject cur = f.getJSONObject("current");
                JSONObject daily = f.getJSONObject("daily");
                double temp = cur.getDouble("temperature_2m");
                int code = cur.optInt("weather_code", 0);
                double max = daily.getJSONArray("temperature_2m_max").getDouble(0);
                double min = daily.getJSONArray("temperature_2m_min").getDouble(0);
                icon = iconFor(code);
                int tNow = (int) Math.round(temp), tMin = (int) Math.round(min), tMax = (int) Math.round(max);
                text = tMin == tMax ? tNow + "℃" : tNow + "℃ " + tMin + "~" + tMax + "℃";
                p.edit().putString(K_TEXT, text).putInt(K_ICON, icon).putString(K_CITY, place[0])
                        .putString(K_FOR, key).putLong(K_FETCHED, now).putLong(K_TRIED, now).apply();
            } catch (Exception e) {
                p.edit().putLong(K_TRIED, now).apply();
            } finally {
                synchronized (Weather.class) {
                    running = false;
                }
            }
            if (text == null) return;
            final String ft = text;
            final int fi = icon;
            new Handler(Looper.getMainLooper()).post(() -> cb.onWeather(ft, fi));
        }, "weather");
        t.setDaemon(true);
        t.start();
    }

    /** {name, lat, lon}: the chosen city, or the public-IP city looked up in the built-in table. */
    private static String[] place(String citySetting) throws Exception {
        String[] chosen = parseCity(citySetting);
        if (chosen != null) return chosen;
        try {
            JSONObject o = new JSONObject(get("https://whois.pconline.com.cn/ipJson.jsp?json=true",
                    Charset.forName("GBK")));
            String name = shortCity(o.optString("city", ""));
            String province = shortProvince(o.optString("pro", ""));
            if (!name.isEmpty()) {
                String[] hit = findIn(province, name);
                if (hit == null) hit = find(name);
                if (hit != null) return hit;
            }
        } catch (Exception ignored) {
            // pconline unreachable or changed its reply: ipinfo below still gives a place.
        }
        JSONObject o = new JSONObject(get("https://ipinfo.io/json", StandardCharsets.UTF_8));
        String[] parts = o.optString("loc", "").split(",");
        if (parts.length != 2) throw new IllegalStateException("no location");
        double lat = Double.parseDouble(parts[0].trim());
        double lon = Double.parseDouble(parts[1].trim());
        return new String[]{"", parts[0].trim(), parts[1].trim()};
    }

    /** "name|lat|lon" from Launcher settings, or null for automatic locating. */
    private static String[] parseCity(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split("\\|");
        if (p.length != 3) return null;
        try {
            double lat = Double.parseDouble(p[1]);
            double lon = Double.parseDouble(p[2]);
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return null;
            return new String[]{p[0], p[1], p[2]};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String shortCity(String s) {
        s = s == null ? "" : s.trim();
        if (s.endsWith("市") && s.length() > 1) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String shortProvince(String s) {
        s = s == null ? "" : s.trim();
        for (String suffix : new String[]{"维吾尔自治区", "回族自治区", "壮族自治区", "特别行政区", "自治区", "省", "市"}) {
            if (s.endsWith(suffix) && s.length() > suffix.length()) return s.substring(0, s.length() - suffix.length());
        }
        return s;
    }

    /** City of the given province in the table, as {name, lat, lon}. */
    private static String[] findIn(String province, String name) {
        if (province.isEmpty()) return null;
        for (String[] row : CITIES) {
            if (!row[0].equals(province)) continue;
            for (int i = 1; i < row.length; i++) {
                if (row[i].startsWith(name + "|")) return entry(row[i]);
            }
        }
        return null;
    }

    /** City of that name in the table, as {name, lat, lon}. */
    private static String[] find(String name) {
        String prefix = name + "|";
        for (String[] row : CITIES) {
            for (int i = 1; i < row.length; i++) {
                if (row[i].startsWith(prefix)) return entry(row[i]);
            }
        }
        return null;
    }

    private static String[] entry(String s) {
        String[] p = s.split("\\|");
        return new String[]{p[0], p[1], p[2]};
    }

    private static String get(String url, Charset charset) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android TV) TvHome/weather");
        try {
            if (c.getResponseCode() != 200) throw new IllegalStateException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return new String(out.toByteArray(), charset);
            }
        } finally {
            c.disconnect();
        }
    }

    /**
     * Prefecture-level cities by province: {"province", "name|lat|lon", ...}, seats of the cities.
     * Generated from the Open-Meteo geocoder (pinyin names, admin1 checked) and hand-checked where the
     * geocoder had no entry or a wrong namesake.
     */
    static final String[][] CITIES = {
{"北京", "北京|39.9075|116.3972"},
{"天津", "天津|39.1422|117.1767"},
{"上海", "上海|31.2222|121.4581"},
{"重庆", "重庆|29.5603|106.5577"},
{"河北", "石家庄|38.0414|114.4786", "唐山|39.6438|118.1832", "秦皇岛|39.9410|119.5894", "保定|38.8729|115.4625", "邯郸|36.6100|114.4876", "邢台|37.0622|114.4927", "张家口|40.7834|114.8714", "承德|40.9519|117.9588", "沧州|38.3112|116.8533", "廊坊|39.5208|116.7147", "衡水|37.7391|115.6835"},
{"山西", "太原|37.8694|112.5603", "大同|40.0936|113.2914", "长治|36.1839|113.1053", "晋城|35.5022|112.8328", "临汾|36.0889|111.5189", "运城|35.0231|110.9928", "阳泉|37.8575|113.5633", "朔州|39.3158|112.4225", "晋中|37.6840|112.7547", "忻州|38.4092|112.7333", "吕梁|37.5192|111.1444"},
{"内蒙古", "呼和浩特|40.8106|111.6522", "包头|40.6516|109.8439", "鄂尔多斯|39.6086|109.7816", "赤峰|42.2683|118.9636", "通辽|43.6125|122.2653", "呼伦贝尔|49.2114|119.7558", "乌兰察布|40.9930|113.1330", "巴彦淖尔|40.9264|107.7390", "乌海|39.6844|106.8158"},
{"辽宁", "沈阳|41.7922|123.4328", "大连|38.9122|121.6022", "鞍山|41.1236|122.9900", "抚顺|41.8867|123.9436", "本溪|41.2886|123.7650", "丹东|40.1292|124.3947", "锦州|41.1078|121.1417", "营口|40.6647|122.2318", "阜新|42.0156|121.6589", "辽阳|41.2719|123.1731", "盘锦|41.1210|122.0739", "铁岭|42.2931|123.8414", "朝阳|41.5703|120.4586", "葫芦岛|40.7524|120.8355"},
{"吉林", "长春|43.8800|125.3228", "吉林|43.8465|126.5608", "四平|43.1614|124.3778", "通化|41.7197|125.9264", "白山|41.9385|126.4197", "松原|45.1290|124.8277", "白城|45.6175|122.8330", "延吉|42.8882|129.5024", "辽源|42.9030|125.1440"},
{"黑龙江", "哈尔滨|45.7500|126.6500", "齐齐哈尔|47.3392|123.9615", "牡丹江|44.5480|129.6259", "佳木斯|46.7971|130.3112", "大庆|46.5833|125.0000", "鸡西|45.2932|130.9622", "双鸭山|46.6769|131.1327", "伊春|47.7214|128.8753", "七台河|45.7680|130.9953", "鹤岗|47.3473|130.2903", "黑河|50.2441|127.4902", "绥化|46.6481|126.9666"},
{"江苏", "南京|32.0617|118.7778", "苏州|31.3041|120.5954", "无锡|31.5689|120.2886", "常州|31.7736|119.9540", "镇江|32.2109|119.4551", "扬州|32.3972|119.4358", "泰州|32.4907|119.9081", "南通|32.0303|120.8747", "盐城|33.3575|120.1573", "淮安|33.5886|119.0192", "宿迁|33.9492|118.2958", "徐州|34.2044|117.2839", "连云港|34.5984|119.2156"},
{"浙江", "杭州|30.2936|120.1614", "宁波|29.8782|121.5494", "温州|27.9994|120.6668", "嘉兴|30.7522|120.7500", "湖州|30.8703|120.0933", "绍兴|30.0024|120.5786", "金华|29.1068|119.6442", "衢州|28.9594|118.8686", "舟山|29.9887|122.2049", "台州|28.6627|121.4331", "丽水|28.4604|119.9103"},
{"安徽", "合肥|31.8639|117.2808", "蚌埠|32.9408|117.3608", "芜湖|31.3526|118.4295", "淮南|32.6264|116.9969", "马鞍山|31.6858|118.5101", "淮北|33.9744|116.7917", "铜陵|30.9500|117.7833", "安庆|30.5136|117.0472", "黄山|29.7114|118.3125", "滁州|32.3219|118.2978", "阜阳|32.9000|115.8167", "宿州|33.6361|116.9789", "六安|31.7356|116.5169", "亳州|33.8772|115.7703", "池州|30.6613|117.4778", "宣城|30.9525|118.7553"},
{"福建", "福州|26.0614|119.3061", "厦门|24.4798|118.0819", "泉州|24.9139|118.5858", "漳州|24.5133|117.6556", "莆田|25.4394|119.0103", "三明|26.2486|117.6186", "南平|26.6450|118.1736", "龙岩|25.0749|117.0178", "宁德|26.6617|119.5228"},
{"江西", "南昌|28.6840|115.8531", "九江|29.7048|116.0021", "赣州|25.8466|114.9326", "景德镇|29.2947|117.2079", "萍乡|27.6167|113.8535", "新余|27.8043|114.9334", "鹰潭|28.2333|117.0000", "吉安|27.1172|114.9793", "宜春|27.8333|114.4000", "抚州|27.9600|116.3333", "上饶|28.4518|117.9429"},
{"山东", "济南|36.6683|116.9972", "青岛|36.0649|120.3804", "烟台|37.4765|121.4408", "威海|37.5091|122.1136", "潍坊|36.7100|119.1019", "淄博|36.7906|118.0633", "临沂|35.0631|118.3428", "济宁|35.4050|116.5814", "泰安|36.1853|117.1200", "日照|35.4141|119.5291", "东营|37.4627|118.4917", "德州|37.4466|116.3671", "聊城|36.4506|116.0025", "滨州|37.3667|118.0167", "菏泽|35.2393|115.4736", "枣庄|34.8647|117.5542"},
{"河南", "郑州|34.7578|113.6486", "洛阳|34.6735|112.4368", "开封|34.7986|114.3074", "新乡|35.1903|113.8015", "安阳|36.0960|114.3828", "焦作|35.2392|113.2391", "许昌|34.0319|113.8630", "平顶山|33.7309|113.3155", "南阳|33.0052|112.5466", "信阳|32.0958|114.1203", "周口|33.6147|114.6499", "商丘|34.4143|115.6561", "驻马店|32.9838|114.0259", "濮阳|35.7564|115.0436", "漯河|33.5742|114.0326", "三门峡|34.7808|111.1929", "鹤壁|35.7323|114.2862", "济源|35.0891|112.5881"},
{"湖北", "武汉|30.5833|114.2667", "宜昌|30.7144|111.2847", "襄阳|32.0422|112.1448", "荆州|30.3503|112.1903", "黄石|30.2471|115.0481", "十堰|32.6475|110.7781", "荆门|31.0336|112.2047", "孝感|30.9269|113.9222", "黄冈|30.4514|114.8704", "咸宁|29.8435|114.3220", "随州|31.7111|113.3631", "恩施|30.3000|109.4833"},
{"湖南", "长沙|28.1987|112.9709", "株洲|27.8333|113.1500", "湘潭|27.8500|112.9000", "衡阳|26.8895|112.6189", "岳阳|29.3745|113.0948", "常德|29.0321|111.6984", "张家界|29.1294|110.4783", "益阳|28.5540|112.3550", "郴州|25.8000|113.0333", "永州|26.4239|111.6131", "怀化|27.5634|110.0040", "娄底|27.7344|111.9944", "邵阳|27.2382|111.4621", "吉首|28.3193|109.7335"},
{"广东", "广州|23.1167|113.2500", "深圳|22.5455|114.0683", "珠海|22.2769|113.5678", "佛山|23.0268|113.1315", "东莞|23.0180|113.7487", "中山|22.5231|113.3791", "惠州|23.1115|114.4152", "汕头|23.3549|116.6788", "江门|22.5833|113.0833", "湛江|21.2339|110.3875", "茂名|21.6663|110.9136", "肇庆|23.0489|112.4609", "梅州|24.2886|116.1177", "汕尾|22.7820|115.3475", "河源|23.7333|114.6833", "阳江|21.8556|111.9627", "清远|23.7000|113.0333", "潮州|23.6540|116.6226", "揭阳|23.5418|116.3658", "云浮|22.9279|112.0381", "韶关|24.8000|113.5833"},
{"广西", "南宁|22.8167|108.3167", "桂林|25.2802|110.2964", "柳州|24.3240|109.4070", "北海|21.4835|109.1155", "梧州|23.4805|111.2885", "玉林|22.6305|110.1469", "钦州|21.9825|108.6506", "贵港|23.1160|109.5947", "百色|23.8901|106.6268", "河池|24.6928|108.0838", "贺州|24.4036|111.5667", "来宾|23.7474|109.2222", "崇左|22.3816|107.3683", "防城港|21.7694|108.3566"},
{"海南", "海口|20.0342|110.3465", "三亚|18.2543|109.5095", "儋州|19.5210|109.5760", "琼海|19.2425|110.4642"},
{"四川", "成都|30.6667|104.0667", "绵阳|31.4678|104.6817", "德阳|31.1302|104.3820", "乐山|29.5623|103.7639", "南充|30.7951|106.0847", "宜宾|28.7593|104.6399", "泸州|28.8903|105.4257", "自贡|29.3416|104.7769", "攀枝花|26.5851|101.7128", "广元|32.4420|105.8230", "遂宁|30.5080|105.5733", "内江|29.5835|105.0622", "眉山|30.0439|103.8370", "广安|30.4741|106.6370", "达州|31.2106|107.4631", "雅安|29.9852|102.9990", "巴中|31.8694|106.7443", "资阳|30.1211|104.6481", "马尔康|31.9006|102.2209", "康定|30.0022|101.9569", "西昌|27.8964|102.2634"},
{"贵州", "贵阳|26.5833|106.7167", "遵义|27.6867|106.9072", "六盘水|26.5944|104.8333", "安顺|26.2500|105.9333", "毕节|27.3019|105.2863", "铜仁|27.7172|109.1853", "凯里|26.5858|107.9797", "都匀|26.2667|107.5167", "兴义|25.0962|104.9064"},
{"云南", "昆明|25.0389|102.7183", "大理|25.5847|100.2123", "丽江|26.8688|100.2207", "曲靖|25.4833|103.7833", "玉溪|24.3550|102.5422", "保山|25.1163|99.1637", "昭通|27.3167|103.7167", "普洱|22.7890|100.9750", "临沧|23.8797|100.0945", "蒙自|24.9399|100.1040", "景洪|22.0090|100.7970", "楚雄|25.0364|101.5456", "文山|23.3631|104.2505", "芒市|24.4533|98.5704", "香格里拉|27.8251|99.7078"},
{"西藏", "拉萨|29.6500|91.1000", "日喀则|29.3519|89.3100", "昌都|31.1304|97.1798", "林芝|29.6488|94.3551", "山南|29.2421|91.7397", "那曲|31.4768|92.0573"},
{"陕西", "西安|34.2583|108.9286", "咸阳|34.3378|108.7026", "宝鸡|34.3678|107.2370", "渭南|34.5035|109.5089", "汉中|33.0751|107.0221", "延安|36.5989|109.4917", "榆林|38.2850|109.7340", "安康|32.6800|109.0172", "商洛|33.8667|109.9306", "铜川|34.8988|108.9506"},
{"甘肃", "兰州|36.0570|103.8399", "天水|34.5795|105.7424", "白银|36.5470|104.1702", "酒泉|39.7432|98.5174", "张掖|38.9342|100.4517", "武威|37.9267|102.6320", "嘉峪关|39.8112|98.2862", "平凉|35.5392|106.6861", "庆阳|35.7098|107.6445", "定西|35.5709|104.6230", "陇南|33.3979|104.9170"},
{"青海", "西宁|36.6255|101.7574", "海东|36.5020|102.1040", "格尔木|36.4067|94.9006"},
{"宁夏", "银川|38.4681|106.2731", "石嘴山|38.9808|106.3892", "吴忠|37.9867|106.2010", "固原|36.0067|106.2808", "中卫|37.5113|105.1907"},
{"新疆", "乌鲁木齐|43.8010|87.6005", "喀什|39.4672|75.9868", "伊宁|43.9551|81.3286", "克拉玛依|45.5847|84.8872", "库尔勒|41.7606|86.1523", "阿克苏|41.2755|80.2361", "哈密|42.8339|93.5060", "吐鲁番|42.9477|89.1789", "昌吉|44.0078|87.3046", "石河子|44.3023|86.0369"},
{"香港", "香港|22.2780|114.1750"},
{"澳门", "澳门|22.2010|113.5460"},
{"台湾", "台北|25.0530|121.5260", "高雄|22.6160|120.3130", "台中|24.1470|120.6840"},
    };
}
