package nmode.cholsey;

/** The sign of a dynamic synapse. It has no meaning for conventional ones. */
public enum SynapseType {
  INHIBITORY(-1),
  EXCITATORY(1);

  private final int sign;

  SynapseType(int sign) {
    this.sign = sign;
  }

  public int sign() {
    return sign;
  }
}
