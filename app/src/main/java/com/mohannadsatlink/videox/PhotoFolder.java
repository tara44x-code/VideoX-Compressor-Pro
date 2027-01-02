package com.mohannadsatlink.videox;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Locale;

/** صور فولدر اختاره المستخدم بنفسه من منتقي أندرويد، فلا نحتاج إذن قراءة كل صور الهاتف. */
final class PhotoFolder {
    static final int LIMIT = 5000, DEPTH = 8;
    String name = "فولدر";
    /** الصور الموجودة بالفولدر نفسه، ثم صور الفولدرات التي بداخله. */
    final ArrayList<Photo> direct = new ArrayList<>(), nested = new ArrayList<>();
    long directSize, nestedSize;

    /** صورة ومكانها داخل الفولدر، مثل «سفر/بصرة»، حتى ترجع بعد الضغط لنفس المكان. */
    static final class Photo {
        final Uri uri; final String place, order;
        Photo(Uri uri, String place, String name) { this.uri = uri; this.place = place; order = key(place + "/" + name); }
        /** ترتيب طبيعي: صورة 2 قبل صورة 10، حتى يكون الترقيم بنفس ترتيب الأسماء. */
        private static String key(String text) {
            StringBuilder out = new StringBuilder(); int i = 0; String s = text.toLowerCase(Locale.US);
            while (i < s.length()) {
                char c = s.charAt(i); if (c < '0' || c > '9') { out.append(c); i++; continue; }
                int end = i; while (end < s.length() && s.charAt(end) >= '0' && s.charAt(end) <= '9') end++;
                for (int n = end - i; n < 20; n++) out.append('0'); out.append(s, i, end); i = end;
            }
            return out.toString();
        }
    }
    private static final class Node { final String id, place; final int depth; Node(String id, String place, int depth) { this.id = id; this.place = place; this.depth = depth; } }

    static PhotoFolder scan(Context context, Uri tree) throws Exception {
        PhotoFolder folder = new PhotoFolder(); String root = DocumentsContract.getTreeDocumentId(tree); folder.name = nameOf(context, DocumentsContract.buildDocumentUriUsingTree(tree, root));
        ArrayDeque<Node> waiting = new ArrayDeque<>(); waiting.add(new Node(root, "", 0));
        while (!waiting.isEmpty() && folder.direct.size() + folder.nested.size() < LIMIT) {
            Node node = waiting.poll();
            try (Cursor c = context.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, node.id), new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE}, null, null, null)) {
                if (c == null) { if (node.depth == 0) throw new IllegalStateException("تعذر فتح الفولدر"); continue; }
                while (c.moveToNext()) {
                    String id = c.getString(0), name = c.getString(1), mime = c.getString(2); if (id == null || (name != null && name.startsWith("."))) continue;
                    if (Document.MIME_TYPE_DIR.equals(mime)) { if (node.depth < DEPTH) waiting.add(new Node(id, (node.place.isEmpty() ? "" : node.place + "/") + Storage.cleanName(name), node.depth + 1)); continue; }
                    if (!supported(mime) || folder.direct.size() + folder.nested.size() >= LIMIT) continue;
                    Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, id); long size = c.getLong(3);
                    Photo photo = new Photo(uri, node.place, name == null ? "" : name);
                    if (node.depth == 0) { folder.direct.add(photo); folder.directSize += size; } else { folder.nested.add(photo); folder.nestedSize += size; }
                }
            } catch (RuntimeException unreadable) { if (node.depth == 0) throw unreadable; /* فولدر داخلي مغلق: نكمل بالبقية */ }
        }
        folder.direct.sort((x, y) -> x.order.compareTo(y.order)); folder.nested.sort((x, y) -> x.order.compareTo(y.order)); return folder;
    }

    /** الصور المتحركة تفقد حركتها، والرسومات المتجهة والخام لا يقرؤها أندرويد. */
    static boolean supported(String mime) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.US);
        return m.startsWith("image/") && !m.equals("image/gif") && !m.startsWith("image/svg") && !m.startsWith("image/x-") && !m.startsWith("image/vnd");
    }

    static String nameOf(Context context, Uri document) {
        try (Cursor c = context.getContentResolver().query(document, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0); }
        catch (Exception ignored) { /* الاسم للعرض فقط */ }
        return "فولدر";
    }
}
