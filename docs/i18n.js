/* ==========================================================================
   Naruto Mod — вики. Переключатель языка RU/EN.
   Язык по умолчанию — английский; выбор хранится в localStorage (ключ
   «naruto-lang») и применяется при загрузке каждой страницы.
   Разметка: у переводимых элементов стоит атрибут data-en с английским
   текстом (русский — исходное содержимое). Для атрибутов — data-en-*
   (placeholder, aria-label, title). Без JavaScript страницы остаются
   на русском.
   ========================================================================== */

(function () {
  "use strict";

  var KEY = "naruto-lang";
  var ATTRS = {
    "data-en-placeholder": "placeholder",
    "data-en-aria-label": "aria-label",
    "data-en-title": "title"
  };

  function getLang() {
    try {
      var v = window.localStorage.getItem(KEY);
      if (v === "ru" || v === "en") { return v; }
    } catch (e) { /* localStorage недоступен — язык по умолчанию */ }
    return "en";
  }

  function setLang(lang) {
    try { window.localStorage.setItem(KEY, lang); } catch (e) { /* игнорируем */ }
  }

  function apply() {
    var lang = getLang();
    var i, el, nodes;

    document.documentElement.lang = lang;

    nodes = document.querySelectorAll("[data-en]");
    for (i = 0; i < nodes.length; i++) {
      el = nodes[i];
      if (el.__ru === undefined) { el.__ru = el.textContent; }
      el.textContent = lang === "en" ? el.getAttribute("data-en") : el.__ru;
    }

    // Блоки со смешанным содержимым (ссылки, <strong>, <kbd>): data-en-html
    // заменяет innerHTML целиком; русский вариант хранится в __ruHtml.
    nodes = document.querySelectorAll("[data-en-html]");
    for (i = 0; i < nodes.length; i++) {
      el = nodes[i];
      if (el.__ruHtml === undefined) { el.__ruHtml = el.innerHTML; }
      el.innerHTML = lang === "en" ? el.getAttribute("data-en-html") : el.__ruHtml;
    }

    for (var src in ATTRS) {
      if (!Object.prototype.hasOwnProperty.call(ATTRS, src)) { continue; }
      nodes = document.querySelectorAll("[" + src + "]");
      for (i = 0; i < nodes.length; i++) {
        el = nodes[i];
        var attr = ATTRS[src];
        if (el["__ru_" + attr] === undefined) { el["__ru_" + attr] = el.getAttribute(attr); }
        el.setAttribute(attr, lang === "en" ? el.getAttribute(src) : el["__ru_" + attr]);
      }
    }

    var title = document.querySelector("title[data-en]");
    if (title) {
      if (title.__ru === undefined) { title.__ru = title.textContent; }
      document.title = lang === "en" ? title.getAttribute("data-en") : title.__ru;
    }

    var btn = document.getElementById("lang-toggle");
    if (btn) {
      btn.textContent = lang === "en" ? "RU" : "EN";
      btn.setAttribute(
        "aria-label",
        lang === "en" ? "Переключить на русский" : "Switch to English"
      );
    }

    window.NARUTO_I18N_LANG = lang;
    // Страницы с интерактивной разметкой (крафт-ссылки) перестраиваются по событию.
    try {
      document.dispatchEvent(
        new CustomEvent("naruto-lang", { detail: { lang: lang } })
      );
    } catch (e) { /* старый браузер — просто без перестройки */ }
  }

  window.NARUTO_I18N = {
    lang: getLang,
    t: function (ru, en) { return getLang() === "en" ? en : ru; }
  };

  function init() {
    apply();
    var btn = document.getElementById("lang-toggle");
    if (btn) {
      btn.addEventListener("click", function () {
        setLang(getLang() === "en" ? "ru" : "en");
        apply();
      });
    }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();