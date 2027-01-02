// Modified by EarlyMule-TG (2026-11-30): normal transfers can be redirected to a new partner (makeTransaction).
// Modified by EarlyMule-TG (2027-01-02): optional irregular payment schedule (paymentsDue).
package amlsim.model;

import amlsim.Account;
import amlsim.AccountGroup;
import amlsim.AMLSim;
import amlsim.model.aml.AMLTypology;  // EarlyMule-TG

/**
 * Base class of transaction models
 */
public abstract class AbstractTransactionModel {

    // Transaction model ID
    public static final String SINGLE = "single";  // Make a single transaction to each neighbor account
    public static final String FAN_OUT = "fan_out";  // Send money to all neighbor accounts
    public static final String FAN_IN = "fan_in";  // Receive money from neighbor accounts
    public static final String MUTUAL = "mutual";
    public static final String FORWARD = "forward";
    public static final String PERIODICAL = "periodical";

//    protected static Random rand = new Random(AMLSim.getSeed());

    protected AccountGroup accountGroup;  // Account group object
    protected int interval = 1; // Default transaction interval
    protected long startStep = -1;  // The first step of transactions
    protected long endStep = -1;  // The end step of transactions
    protected boolean isSAR = false;

    /**
     * Get the assumed number of transactions in this simulation
     * @return Number of total transactions
     */
    public int getNumberOfTransactions(){
        return (int)AMLSim.getNumOfSteps() / interval;
    }
    
    /**
     * Set an account object group which has this model
     * 
     * @param accountGroup account group object
     */
    public void setAccountGroup(AccountGroup accountGroup) {
        this.accountGroup = accountGroup;
    }

    /**
     * Get the simulation step range as the period when this model is valid
     * If "startStep" and/or "endStep" is undefined (negative), it returns the largest range
     * @return The total number of simulation steps
     */
    public int getStepRange(){
        long st = startStep >= 0 ? startStep : 0;
        long ed = endStep > 0 ? endStep : AMLSim.getNumOfSteps();
        return (int)(ed - st + 1);
    }

    /**
     * Get transaction model name
     * @return Transaction model name
     */
    public abstract String getModelName();

    
    /**
     * Generate the start transaction step (to decentralize transaction distribution)
     * @param range Simulation step range
     * @return random int value [0, range-1]
     */
    protected static int generateStartStep(int range){
//        return rand.nextInt(range);
        return AMLSim.getRandom().nextInt(range);
    }

    /**
     * Set initial parameters
     * This method will be called when the account is initialized
     * @param interval Transaction interval
     * @param start Start simulation step (It never makes any transactions before this step)
     * @param end End simulation step (It never makes any transactions after this step)
     */
    public void setParameters(int interval, long start, long end){
        this.interval = interval;
        setParameters(start, end);
    }
    
    /**
     * Set initial parameters of the transaction model (for AML typology models)
     * @param start Start simulation step
     * @param end End simulation step
     */
    public void setParameters(long start, long end){
        this.startStep = start;
        this.endStep = end;
    }

    // EarlyMule-TG: irregular payment schedule. Time of the next payment in days, negative before the first one is drawn.
    private double nextPayment = -1.0;

    /**
     * EarlyMule-TG: number of payments a recurring normal model makes on this day.
     * With a schedule shape k > 0 the gaps between payments follow a Weibull distribution with the same mean as the
     * fixed interval (k = 1: Poisson process, k < 1: bursts and long pauses), so the volume stays as configured.
     * With k = 0 it returns 1 without a random draw and the model checks the fixed interval itself (isOnSchedule).
     */
    public int paymentsDue(long step){
        double shape = AMLSim.getSimProp().getScheduleShape();
        if (shape <= 0) {
            return 1;
        }
        if (nextPayment < 0) {
            nextPayment = Math.max(startStep, 0) + AMLSim.getRandom().nextDouble();
        }
        int due = 0;
        while (nextPayment < step + 1) {
            due++;
            double u = 1.0 - AMLSim.getRandom().nextDouble();  // in (0, 1], so the logarithm is finite
            nextPayment += interval / gamma(1.0 + 1.0 / shape) * Math.pow(-Math.log(u), 1.0 / shape);
        }
        return due;
    }

    /** EarlyMule-TG: fixed-interval check of the recurring models; always true when paymentsDue sets the schedule. */
    protected boolean isOnSchedule(long step){
        return AMLSim.getSimProp().getScheduleShape() > 0 || (step - startStep) % interval == 0;
    }

    /** EarlyMule-TG: gamma function for x >= 1 (Lanczos approximation, g = 7), the mean of a Weibull variable. */
    static double gamma(double x){
        double[] c = {0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313,
                -176.61502916214059, 12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7};
        double z = x - 1.0, sum = c[0], t = z + 7.5;
        for (int i = 1; i < c.length; i++) {
            sum += c[i] / (z + i);
        }
        return Math.sqrt(2 * Math.PI) * Math.pow(t, z + 0.5) * Math.exp(-t) * sum;
    }

    /**
     * The new workhorse method.
     * @param step
     * @param account
     */
    public abstract void sendTransactions(long step, Account account);

    /**
     * Generate and register a transaction (for alert transactions)
     * @param step Current simulation step
     * @param amount Transaction amount
     * @param orig Origin account
     * @param dest Destination account
     * @param isSAR Whether this transaction is SAR
     * @param alertID Alert ID
     */
    protected void makeTransaction(long step, double amount, Account orig, Account dest, boolean isSAR, long alertID){
        if(amount <= 0){  // Invalid transaction amount
           // AMLSim.getLogger().warning("Warning: invalid transaction amount: " + amount);
            return;
        }
        String ttype = orig.getTxType(dest);
        if(isSAR) {
            AMLSim.getLogger().fine("Handle transaction: " + orig.getID() + " -> " + dest.getID());
        }
        AMLSim.handleTransaction(step, ttype, amount, orig, dest, isSAR, alertID);
    }

    /**
     * Generate and register a transaction (for cash transactions)
     * @param step Current simulation step
     * @param amount Transaction amount
     * @param orig Origin account
     * @param dest Destination account
     * @param ttype Transaction type
     */
    protected void makeTransaction(long step, float amount, Account orig, Account dest, String ttype){
        AMLSim.handleTransaction(step, ttype, amount, orig, dest, false, -1);
    }

    /**
     * Generate and register a transaction (for normal transactions)
     * @param step Current simulation step
     * @param amount Transaction amount
     * @param orig Origin account
     * @param dest Destination account
     */
    protected void makeTransaction(long step, double amount, Account orig, Account dest){
        // EarlyMule-TG: harder data (data spec section 12, change 1). A share of normal transfers goes to a random
        // account instead of the scheduled partner, so normal accounts also meet new partners. Timing, amount and
        // volume stay as scheduled; typologies are never redirected. No random draw happens when the share is 0,
        // so the original configurations give the same output as before.
        double share = AMLSim.getSimProp().getNewPartnerShare();
        if (share > 0 && !(this instanceof AMLTypology) && AMLSim.getRandom().nextDouble() < share) {
            Account other = AMLSim.getRandomAccount(orig);
            if (other != null) {
                dest = other;
            }
        }
        makeTransaction(step, amount, orig, dest, false, -1);
    }
}
