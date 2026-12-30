export interface TrainingItem {
  itemId: string;
  title: string;
  url: string | null;
  fileName: string | null;
  required: boolean;
}

export interface RoleTraining {
  roleId: string;
  roleName: string;
  items: TrainingItem[];
}

export interface TrainingStep extends TrainingItem {
  roleName: string;
  completedAt: string | null;
  /** Every earlier item of the same role is done. */
  open: boolean;
}

export interface MyTraining {
  done: number;
  total: number;
  requiredLeft: number;
  steps: TrainingStep[];
}

export interface PersonTraining {
  membershipId: string;
  name: string;
  training: MyTraining;
}

export interface NewTrainingItem {
  roleId: string;
  title: string;
  required: boolean;
  /** Exactly one of these two. */
  url?: string;
  file?: File;
}
