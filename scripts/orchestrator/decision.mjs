// Checks a tier 3 decision before it goes on the Decisions page, and turns the maintainer's answer
// into the issue comment, word for word.
//
//   node scripts/orchestrator/decision.mjs check <decision.json>
//   node scripts/orchestrator/decision.mjs comment <decision.json> <answer.json>
//
// Exit codes: 0 fine, 2 the answer is for an older version of the question, 1 anything else.
import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

const ID = /^[a-z0-9-]+$/;
const filled = (value) => typeof value === "string" && value.trim() !== "";

/** Everything wrong with a decision, as sentences. */
export function decisionProblems(decision) {
  const problems = [];
  const need = (object, where, fields) => {
    for (const field of fields) if (!filled(object?.[field])) problems.push(`${where} has no ${field}`);
  };
  if (!Number.isInteger(decision.issue)) problems.push("issue must be a number");
  if (!Number.isInteger(decision.rev) || decision.rev < 1) problems.push("rev must be 1 or more");
  if (!["open", "started", "done", "closed"].includes(decision.status)) problems.push("status must be open, started, done or closed");
  need(decision, "the decision", ["title", "inShort", "askedAt"]);
  if (filled(decision.inShort) && decision.inShort.split(/\s+/).length > 90) problems.push("inShort is over 90 words; keep it to about three sentences");

  const questions = Array.isArray(decision.questions) ? decision.questions : [];
  if (!questions.length) problems.push("there are no questions");
  if (new Set(questions.map(({ id }) => id)).size !== questions.length) problems.push("two questions share an id");
  for (const question of questions) {
    const where = `question ${question.id}`;
    if (!ID.test(question.id ?? "")) problems.push(`${where}: the id must be lower-case letters, digits and dashes`);
    need(question, where, ["title", "eli5"]);
    const options = Array.isArray(question.options) ? question.options : [];
    if (options.length < 2) problems.push(`${where} needs at least two options`);
    if (options.filter(({ recommended }) => recommended === true).length !== 1) problems.push(`${where} must recommend exactly one option`);
    if (new Set(options.map(({ id }) => id)).size !== options.length) problems.push(`${where}: two options share an id`);
    for (const option of options) {
      if (!ID.test(option.id ?? "")) problems.push(`${where}, option ${option.id}: bad id`);
      need(option, `${where}, option ${option.id}`, ["name", "plain", "gain", "lose", "undo", "technical"]);
    }
  }
  const technical = Array.isArray(decision.technical) ? decision.technical : [];
  if (!technical.length) problems.push("there is no technical explanation");
  technical.forEach((section, index) => need(section, `technical section ${index + 1}`, ["heading", "text"]));
  return problems;
}

/** The comment for the issue, or why the answer cannot be used. */
export function answerComment(decision, answer) {
  if (answer.issue !== decision.issue) return { error: "the answer belongs to another issue" };
  if (answer.rev !== decision.rev) return { stale: true, error: `the answer is for version ${answer.rev}, but the question is at version ${decision.rev}` };
  if (!["approved", "rejected"].includes(answer.verdict)) return { error: "the answer has no verdict" };
  const lines = [answer.verdict === "approved" ? "**Decided by the maintainer** on the Decisions page:" : "**The maintainer turned down every option** on the Decisions page."];
  if (answer.verdict === "approved") {
    for (const question of decision.questions) {
      const choice = answer.choices?.find(({ questionId }) => questionId === question.id);
      const option = question.options.find(({ id }) => id === choice?.optionId);
      if (!option) return { error: `there is no valid choice for "${question.title}"` };
      lines.push("", `- ${question.title}`, `  **${option.name}**`);
    }
  } else if (!filled(answer.comment)) return { error: "the options were turned down without a reason" };
  if (filled(answer.comment)) lines.push("", "Comment:", "", ...answer.comment.split("\n").map((line) => `> ${line}`));
  lines.push("", `Answered ${answer.answeredAt}, for version ${answer.rev} of the question.`);
  return { text: lines.join("\n") };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [command, ...files] = process.argv.slice(2);
  try {
    const [decision, answer] = files.map((file) => JSON.parse(readFileSync(file, "utf8")));
    const problems = decision ? decisionProblems(decision) : ["use: check <decision.json> or comment <decision.json> <answer.json>"];
    if (problems.length) {
      for (const problem of problems) console.error(`decision: ${problem}`);
      process.exitCode = 1;
    } else if (command === "check") console.log("decision: ready to publish");
    else if (command === "comment" && answer) {
      const { text, error, stale } = answerComment(decision, answer);
      if (text) console.log(text);
      else {
        console.error(`decision: ${error}`);
        process.exitCode = stale ? 2 : 1;
      }
    } else throw new Error("use check or comment");
  } catch (error) {
    console.error(`decision: ${error.message}`);
    process.exitCode = 1;
  }
}
