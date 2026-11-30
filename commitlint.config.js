// Les messages de commit suivent Conventional Commits (https://www.conventionalcommits.org).
export default {
  extends: ['@commitlint/config-conventional'],
  // Les commits de Dependabot citent des notes de version aux lignes longues.
  ignores: [(message) => /Signed-off-by: dependabot\[bot\]/.test(message)],
};
