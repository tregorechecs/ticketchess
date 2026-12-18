(function () {
  async function initMermaid() {
    if (typeof mermaid === "undefined") {
      return;
    }

    mermaid.initialize({
      startOnLoad: false,
      securityLevel: "loose"
    });

    var blocks = document.querySelectorAll("pre code.language-mermaid");
    for (var index = 0; index < blocks.length; index++) {
      var block = blocks[index];
      var pre = block.parentElement;
      if (!pre || pre.dataset.mermaidProcessed === "true") {
        continue;
      }

      var graphDefinition = block.textContent;
      var container = document.createElement("div");
      container.className = "mermaid";
      var renderId = "mermaid-svg-" + index;

      pre.dataset.mermaidProcessed = "true";
      pre.replaceWith(container);

      try {
        // Sequential render() avoids ID collisions when several diagrams
        // are on the same page (parallel mermaid.run breaks erDiagram SVGs).
        var result = await mermaid.render(renderId, graphDefinition);
        container.innerHTML = result.svg;
        if (typeof result.bindFunctions === "function") {
          result.bindFunctions(container);
        }
      } catch (err) {
        container.textContent = graphDefinition;
        container.setAttribute("data-mermaid-error", "true");
        if (typeof console !== "undefined" && console.error) {
          console.error("Mermaid render failed:", err);
        }
      }
    }
  }

  function start() {
    initMermaid();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", start);
  } else {
    start();
  }
})();
