Goodload Load Tester
=========================================
User friendly and extensible library for automated load testing!


## Failure reports

The SQLite sink records the first failure of each action iteration in
`action_report.error_message`. Successful iterations have a null message.
A failed child also marks its parent as failed. Unnamed checks appear as
`(unnamed)` and still have distinct step IDs. Each step has its own
denominator, so avoid adding group and child counts together.

To see failure counts and percentages of all attempts for each step, run
the following query against the generated SQLite report.

```sql
SELECT m.step_name, s.step_id, s.error_message, s.failure_count, s.failure_percentage
FROM action_error_summary s
LEFT JOIN action_metadata m ON m.step_id = s.step_id;
```

Checks report `Check failed`. Exceptions use their type by default, or the
cause type for a wrapped `ExecutionFailedException`. DSL authors can override
`ExecutionFailedException.getReportMessage()` to return a stable label such as
`FTP timeout`. Keep request data, credentials and unique identifiers out of
the label. Keep the step order and names stable across runners so iterations
can be grouped under their registered step IDs.

## How To Contribute
### Bugs, Issues and Feature Requests
If you have discovered a bug, or want a new feature to be included, create an issue on Github under the project repository.
Bugs, and issues (including feature requests) related to extensibility and user-friendliness will be put on highest priority.
While raising an issue, please mention the use-case, steps to reproduce the bug (if it is a bug) and other such information that may help us and the comminuity to understand your issue and resolve it quickly.
Don't forget to put proper labels on your issues as they will help us in filtering and prioritizing your issue.

Be respectful and polite to others. :)

### Pull Requests
If you want to contribute, you can raise a pull request to merge your work (code or other contribution) to <b>develop</b> branch. The pull requests to merge with <b>master</b> will be rejected for non-priority issues. Before the pull request is merged, it needs to pass certain checks-
<ol>
    <li><b>Approved by a maintainer</b></li>
    <li><b>Security clearance by <a href="https://www.gitguardian.com/">Git Guardian</a></b> : It identifies security issues due to inclusion of information in commits that otherwise should be kept secret (such as passwords and ecryption keys).</li>
    <li><b>Successful Build</b> : The code should build successfully and all the test cases should pass.
    <li><b>Sonar quality gates</b> : When you create a pull request or update your pull request, and the build step completes successfully, a sonar report for your branch is generated at <a href="https://sonarcloud.io/dashboard?id=goodload_goodload">https://sonarcloud.io/dashboard?id=goodload_goodload</a>. At the top-left choose your branch to see the sonar report for your branch. All the quality gates should pass.</li>
    <li><b>Sign Contributor License Agreement (CLA)</b> : We ask you to sign a CLA before we can merge your pull request. You need to do this only the first time you raise a pull request, your acceptance is valid for all your pull requests thereafter. The CLA Assistant Bot will ask you to sign the CLA if you haven't already done so. Note that if we change our CLA at any time, then you might need to read and sign it again. You can find a copy of the license <a href="https://gist.github.com/divyanshshekhar/be495242398e3f8a6a8202b9e3d0ce11">here</a>.
</ol>

#### Raising effective pull request
<ol>
    <li>Keep the title short and to the point.</li>
    <li>Use title format "ISS &lt;Issue Number&gt; : &lt;Description&gt" if the pull request addresses an issue that has been raised on GitHub.</li>
    <li>Describe your work in detail in description of the pull request.</li>
    <li>If you are queried for more information about the PR, please provide it as soon as possible.</li>
    <li>A PR will be <b>closed</b> if it remains inactive for more than <i>2 months</i></li>
    <li>Be respectful and polite to others.</li>
</ol>

After the pull request has been merged with develop or master branch, the build is run again, along with the sonar quality gates. This time, whole code in the develop or master branch is analyzed by Sonar.

## License and Copyright
Copyright (C) 2021 Divyansh Shekhar Gaur

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
