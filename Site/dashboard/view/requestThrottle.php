<?php
/**
 * Information about VEuPathDB webapp request throttling
 */
$throttle_manager = new lib\modules\RequestThrottle();

// handle POST to set throttle enabled/disabled
if ($_SERVER['REQUEST_METHOD'] == "POST" && in_array($_POST['enabled'] ?? null, ['true', 'false'], true)) {
  // form values are always strings; convert to a real boolean
  $success = $throttle_manager->setEnabled($_POST['enabled'] === 'true');
  if (!$success)
    echo "<span class='fatal'>ERROR applying updates</span>";
}

// assign values for display
$enabled = $throttle_manager->getEnabled();
$config = $throttle_manager->getConfig();
$status = $throttle_manager->getStatus();

?>

<h2>Request Throttling</h2>
<form method="POST">
  <p>
    Throttling Enabled?
    <?php if ($enabled === null): ?>
      Unknown (error occurred)
    <?php else: ?>
      <select name="enabled">
        <option value="true"<?= $enabled === true ? ' selected' : '' ?>>true</option>
        <option value="false"<?= $enabled === false ? ' selected' : '' ?>>false</option>
      </select>
      <input type="submit" value='Apply'/>
    <?php endif; ?>
  </p>
</form>

<h2>Filter Configuration</h2>
<pre id="throttleConfig">
  <?= $config ?>
</pre>

<h2>Filter Status</h2>
<pre id="throttleStatus">
  <?= $status ?>
</pre>
