// The name matters: the CI action reads commitlint.config.mjs and silently
// falls back to the plain conventional rules when it is missing.
export default {
  extends: ['@commitlint/config-conventional'],
  // Dependabot writes release notes and tables into its commit bodies, with
  // lines far over the limit, and nobody can edit them. Its titles are already
  // set to the conventional format in .github/dependabot.yml.
  ignores: [(message) => /^Signed-off-by: dependabot\[bot\]/m.test(message)],
};
