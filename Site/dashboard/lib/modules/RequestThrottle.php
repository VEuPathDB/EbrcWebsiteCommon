<?php namespace lib\modules;

use Exception;
use lib\ {
  JolReadOperation,
  JolRequest,
  JolWriteOperation,
};

class RequestThrottle extends JolModule {

  protected function get_mbean(): string {
    return $this->wdk_mbean_domain . ':type=RequestThrottle,path=' . $this->path_name;
  }

  /**
   * @return ?bool current setting, or null if it could not be read
   */
  public function getEnabled(): ?bool {
    return $this->doRead("Enabled");
  }

  public function getConfig(): string {
    return $this->doRead("Config") ?? '';
  }

  public function getStatus(): string {
    return $this->doRead("Status") ?? '';
  }

  function doRead(string $attribute): mixed {
    $req = new JolRequest($this->jol_base_url);
    $read = new JolReadOperation([
      'mbean'     => $this->get_mbean(),
      'attribute' => $attribute
    ]);
    $req->add_operation($read);
    $response = $req->invoke();
    if ($response->has_error()) {
      trigger_error('Error. Response was ' .
        substr($response->get_json_result(), 0, 200) .
        "...\nFor request " . $req->http_postdata_as_json());
      return null;
    }

    /**
     * If response->has_error returns false, then we know that the type of the
     * response array values is JolQueryResultItemSuccess.
     *
     * @noinspection PhpPossiblePolymorphicInvocationInspection
     */
    return $response[0]->value();
  }

  /**
   * @return boolean TRUE if operation was successful, otherwise FALSE
   * @throws Exception
   */
  public function setEnabled(bool $enabled): bool {
    $req = new JolRequest($this->jol_base_url);
    $write = new JolWriteOperation([
      'mbean'     => $this->get_mbean(),
      'attribute' => 'Enabled',
      'value'     => $enabled
    ]);
    $req->add_operation($write);
    $response = $req->invoke();
    return $response->is_success();
  }
}
