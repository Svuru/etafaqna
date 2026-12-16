const email = "miro@outlook.ie";
const subject = encodeURIComponent("طلب حذف حساب اتفقنا التجريبي");
const body = encodeURIComponent("أطلب حذف حسابي في تجربة اتفقنا وبياناتي المرتبطة به. أرجو تأكيد التنفيذ وتوضيح أي بيانات محتفظ بها وسبب ذلك ومدته.");
const request = `
<h2>إزاي تطلب حذف الحساب والبيانات؟</h2>
<ol><li>افتح رسالة من البريد المرتبط بحساب اتفقنا التجريبي. لا تحتاج إلى تثبيت التطبيق.</li>
<li>اكتب «طلب حذف حساب اتفقنا التجريبي» وأرسلها إلى <bdi dir="ltr">${email}</bdi>. لا ترفق عقودًا أو مستندات هوية أو كلمات مرور أو أكواد تحقق.</li>
<li>لو فقدت الوصول للبريد، راسلنا لبحث طريقة أخرى لتأكيد ملكية الحساب قبل تنفيذ الطلب.</li></ol>
<a class="button" href="mailto:${email}?subject=${subject}&amp;body=${body}">فتح رسالة طلب الحذف</a>
<p>راجع الرسالة واضغط إرسال بنفسك. فتح الرابط أو تسجيل الخروج أو حذف التطبيق لا يحذف الحساب.</p>
<h2>ماذا يحدث بعد الإرسال؟</h2>
<p>يراجع فريق اتفقنا الطلب يدويًا ويؤكد ملكية الحساب، ثم يحذف حساب التطبيق وبياناته المرتبطة، بما فيها الملف الشخصي والمسودات الخاصة وبيانات التحقق غير اللازمة. لا يحذف ذلك حساب Google نفسه.</p>
<p>نراجع كل عقد مشترك على حدة لحماية حقوق الأطراف. إذا لزم الاحتفاظ بجزء من عقد أو دليل توقيع أو سجل لأسباب قانونية أو أمنية، نوضح لك البيانات والسبب والمدة أو معيار انتهائها، ونؤكد لك النتيجة بالبريد. لا توجد مدة موحدة معتمدة للتجربة. لا نتحكم في النسخ التي صدّرها الآخرون أو الملفات المحفوظة خارج التطبيق.</p>`;
const policy = `
<p>تخص هذه السياسة تجربة تطبيق اتفقنا فقط. استخدم بيانات وهمية ولا ترفع عقودًا حقيقية أو وثائق هوية فعلية.</p>
<h2>ما الذي نستخدمه ولماذا؟</h2>
<p>يساعدنا حساب Google ومعرّف المستخدم والاسم والبريد والصورة المتاحة في تسجيل الدخول وعرض ملفك. نستخدم بيانات الاتصال التي تقدمها لتوجيه الدعوات، وبيانات العقد وبنوده ومرفقاته وبصماتها والإصدارات والموافقات والتوقيعات لتنظيم الاتفاق والتحقق منه.</p>
<p>نستخدم بيانات الأجهزة ومفاتيح المرور العامة ونتائج التحقق وسجلات النشاط والأوقات لحماية الحساب وتوثيق الإجراءات. تتيح الكاميرا مسح الرموز وتصوير المستندات. يجري فحص صور الهوية محليًا وقد تُرسل نتائج وأدلة تحقق للخادم.</p>
<h2>من يمكنه الاطلاع؟</h2>
<p>يظهر للأطراف ما يلزم لمراجعة العقد، وقد تعرض صفحة التحقق حالة المستند لمن لديه مرجعه. تستخدم التجربة Google Firebase لتسجيل الدخول وحفظ البيانات وCloudflare لتشغيل الخادم. مزامنة PDF السحابية متوقفة في التجربة.</p>
<p>عند طلب التحليل بالذكاء الاصطناعي قد يُرسل نص العقد أو صورة معاينة إلى Google Gemini. تجنب إدخال بيانات حساسة.</p>
<h2>الحفظ والاختيارات</h2>
<p>تُرسل طلبات الخادم عبر HTTPS. قد تبقى نسخ محلية على الجهاز. نحتفظ بالبيانات لتشغيل الحساب وتوثيق الاتفاقات خلال التجربة، ونراجع الحاجة إلى الاحتفاظ عند طلب الحذف أو انتهاء التجربة. يمكنك رفض إذن الكاميرا، وتجنب التحليل، ومراسلتنا للتصحيح أو الاستفسار عن الخصوصية على <a href="mailto:${email}">${email}</a>.</p>
<a href="/delete-account">الانتقال لصفحة طلب الحذف</a>`;

export function stagingPrivacyPage(req, env) {
  if (env.ENVIRONMENT !== "staging" || env.FIREBASE_PROJECT_ID !== "etafaqna-staging") return null;
  const path = new URL(req.url).pathname;
  if (!["/privacy", "/delete-account"].includes(path) || !["GET", "HEAD"].includes(req.method)) return null;
  const privacy = path === "/privacy";
  const title = privacy ? "سياسة الخصوصية" : "طلب حذف الحساب والبيانات";
  const html = `<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>${title} | اتفقنا التجريبي</title>
<style>body{margin:0;background:#f6f5ee;color:#153a37;font:1.12rem/1.95 system-ui,sans-serif}main{max-width:42rem;margin:auto;padding:2rem 6vw 4rem}header{font-weight:bold;border-bottom:1px solid #b5c6bf;padding-bottom:1rem}h1{font-size:2rem;line-height:1.45}h2{font-size:1.32rem;margin-top:2rem}a{color:#056859;overflow-wrap:anywhere}ol{padding-inline-start:1.4rem}.button{display:inline-block;color:white;background:#075c50;border-radius:1rem;padding:.65rem 1.3rem;text-decoration:none}footer{margin-top:2rem;border-top:1px solid #b5c6bf;padding-top:1rem}</style>
<main><header>اتفقنا · النسخة التجريبية</header><h1>${title}</h1>${privacy ? policy : ""}${request}
<footer>آخر تحديث ١٦ ديسمبر ٢٠٢٦ · <a href="${privacy ? "/delete-account" : "/privacy"}">${privacy ? "طلب الحذف" : "سياسة الخصوصية"}</a></footer></main></html>`;
  return new Response(req.method === "HEAD" ? null : html, {headers: {
    "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store",
    "Referrer-Policy": "no-referrer", "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'"
  }});
}
