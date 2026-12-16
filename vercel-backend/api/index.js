const { getConfigStatus } = require("../lib/firebaseAdmin");

module.exports = async function handler(req, res) {
  if (req.method === "OPTIONS") {
    res.status(204).end();
    return;
  }

  const status = getConfigStatus();
  res.status(200).json({
    ok: true,
    service: "mio-vercel-backend",
    endpoints: {
      notify: "/api/notify",
      turn: "/api/turn",
      deleteStory: "/api/delete-story",
      cleanupMessages: "/api/cleanup-messages",
    },
    ...status,
  });
};
